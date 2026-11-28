package app.dayline.calendar;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.provider.ContactsContract.Contacts;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.Map;

/** One on-device archive. A completed run and its checkpoint commit together. */
final class Archive extends SQLiteOpenHelper {
    private static Archive instance;
    static synchronized Archive get(Context context) {
        if (instance == null) instance = new Archive(context.getApplicationContext());
        return instance;
    }
    private final Context context;
    private Archive(Context context) {
        super(context, "dayline-history.db", null, 1);
        this.context = context;
        setWriteAheadLoggingEnabled(true);
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE calls (event TEXT PRIMARY KEY, record TEXT NOT NULL) WITHOUT ROWID");
        db.execSQL("CREATE TABLE people (lookup TEXT PRIMARY KEY, modified INTEGER, person TEXT NOT NULL, card BLOB NOT NULL) WITHOUT ROWID");
        db.execSQL("CREATE TABLE checkpoint (id INTEGER PRIMARY KEY, finished INTEGER, day TEXT)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { throw new IllegalStateException("Unsupported archive version"); }

    JSONObject stats() throws Exception {
        SQLiteDatabase db = getReadableDatabase();
        JSONObject result = new JSONObject();
        result.put("calls", DatabaseUtils.queryNumEntries(db,"calls"));
        result.put("people", DatabaseUtils.queryNumEntries(db,"people"));
        try (Cursor c = db.rawQuery("SELECT finished,day FROM checkpoint WHERE id=1",null)) {
            if (c.moveToFirst()) result.put("last",c.getLong(0)).put("day",c.getString(1));
        }
        return result;
    }

    void merge(Map<String, JSONArray> events, Map<String, JSONObject> people) throws Exception {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c=db.rawQuery("SELECT event,record FROM calls",null)) {
            while(c.moveToNext()){
                String key=c.getString(0);
                JSONArray archived=new JSONArray(c.getString(1));
                JSONArray live=events.get(key);
                if(live==null)events.put(key,archived);
                else if(archived.length()>6){
                    live.put(6,archived.getString(6));
                    if(archived.length()>7)live.put(7,archived.getString(7));
                }
            }
        }
        try (Cursor c=db.rawQuery("SELECT person FROM people",null)) {
            while(c.moveToNext()) {
                JSONObject p=new JSONObject(c.getString(0));
                people.putIfAbsent(p.getString("id"),p);
            }
        }
    }

    synchronized void export(android.net.Uri destination) throws Exception {
        SQLiteDatabase db=getReadableDatabase();
        if(!stats().has("last") && DatabaseUtils.queryNumEntries(db,"calls")==0)throw new IOException("No backup yet");
        try (java.io.OutputStream target=context.getContentResolver().openOutputStream(destination,"wt")) {
            if(target==null)throw new IOException("Destination unavailable");
            try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(target)){
                zip.putNextEntry(new java.util.zip.ZipEntry("calls.jsonl"));
                try(Cursor c=db.rawQuery("SELECT record FROM calls ORDER BY event",null)){
                    while(c.moveToNext()){
                        JSONArray a=new JSONArray(c.getString(0));
                        JSONObject rec=new JSONObject().put("startMillis",a.getLong(0)).put("seconds",a.getLong(1))
                                .put("type",a.getInt(2)).put("number",a.getString(3)).put("presentation",a.getInt(4)).put("region",a.getString(5));
                        if(a.length()>7)rec.put("contactName",a.getString(7));
                        zip.write((rec.toString()+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                }
                zip.closeEntry();zip.putNextEntry(new java.util.zip.ZipEntry("contacts.vcf"));
                try(Cursor c=db.rawQuery("SELECT card FROM people",null)){
                    byte[] buf=new byte[8192];
                    while(c.moveToNext())try(java.util.zip.GZIPInputStream in=new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(c.getBlob(0)))){
                        int n;while((n=in.read(buf))!=-1)zip.write(buf,0,n);
                        zip.write('\n');
                    }
                }
                zip.closeEntry();
            }
        }
    }

    private boolean writeCalls(SQLiteDatabase db,CallStore live,Map<String,JSONArray> events,
                               java.util.function.BooleanSupplier cancelled) throws Exception {
        for(Map.Entry<String,JSONArray> event:events.entrySet()){
            if(cancelled.getAsBoolean())return false;
            JSONArray record=event.getValue();
            String owner=live.currentContact(record);
            String name=live.contactName(owner);
            String previous=null;
            try(Cursor old=db.rawQuery("SELECT record FROM calls WHERE event=?",new String[]{event.getKey()})){
                if(old.moveToFirst()){
                    previous=old.getString(0);
                    JSONArray prior=new JSONArray(previous);
                    if(prior.length()>6){
                        owner=prior.getString(6);
                        name=live.contactName(owner);
                        if(name==null)name=prior.optString(7,"");
                    }
                }
            }
            if(owner!=null && !owner.isEmpty()){
                record.put(6,owner);
                if(name!=null && !name.isEmpty())record.put(7,name);
            }
            String value=record.toString();
            if(!value.equals(previous))
                db.execSQL("INSERT OR REPLACE INTO calls(event,record) VALUES(?,?)",new Object[]{event.getKey(),value});
        }
        return true;
    }

    synchronized boolean captureCalls(java.util.function.BooleanSupplier cancelled) throws Exception {
        CallStore live=new CallStore(context);
        Map<String,JSONArray> events=live.events();
        if(cancelled.getAsBoolean())return false;
        if(context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)==android.content.pm.PackageManager.PERMISSION_GRANTED){
            try{live.phoneContacts();}catch(RuntimeException ignored){/* Call rows can be saved without names. */}
        }
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransactionNonExclusive();
        try{
            if(!writeCalls(db,live,events,cancelled)||cancelled.getAsBoolean())return false;
            db.setTransactionSuccessful();
            return true;
        }finally{db.endTransaction();}
    }

    synchronized boolean capture(boolean automatic, java.util.function.BooleanSupplier cancelled) throws Exception {
        SQLiteDatabase db=getWritableDatabase();
        final String day=LocalDate.now().toString();
        if (automatic && day.equals(stats().optString("day"))) return true;
        CallStore live=new CallStore(context);
        Map<String,JSONArray> events=live.events();
        Map<String,JSONObject> people=live.phoneContacts();
        String[] fields={Contacts.LOOKUP_KEY,Contacts.DISPLAY_NAME_PRIMARY,Contacts.CONTACT_LAST_UPDATED_TIMESTAMP};
        db.beginTransactionNonExclusive();
        try (Cursor contacts=context.getContentResolver().query(Contacts.CONTENT_URI,fields,null,null,null)) {
            if(contacts==null) throw new IOException("Contacts unavailable");
            if(!writeCalls(db,live,events,cancelled))return false;
            while(contacts.moveToNext()){
                if(cancelled.getAsBoolean()) return false;
                String lookup=contacts.getString(0);
                if(lookup==null) continue;
                long modified=contacts.getLong(2);
                JSONObject p=people.get("contact:"+lookup);
                if(p==null) p=new JSONObject().put("id","contact:"+lookup).put("name",contacts.getString(1)==null?"Unnamed contact":contacts.getString(1)).put("numbers",new JSONArray());
                String record=p.toString();
                try(Cursor previous=db.rawQuery("SELECT modified,person FROM people WHERE lookup=?",new String[]{lookup})){
                    if(previous.moveToFirst() && previous.getLong(0)==modified && record.equals(previous.getString(1))) continue;
                }
                Uri uri=Uri.withAppendedPath(Contacts.CONTENT_VCARD_URI, Uri.encode(lookup));
                byte[] card;
                try(InputStream src=context.getContentResolver().openInputStream(uri)){
                    if(src==null)throw new IOException("Contact card unavailable");
                    card=ContactCard.compress(src);
                }
                ContentValues v=new ContentValues();
                v.put("lookup",lookup);v.put("modified",modified);v.put("person",record);v.put("card",card);
                if(db.replaceOrThrow("people",null,v)==-1)throw new IOException("Could not archive contact");
            }
            if(cancelled.getAsBoolean()) return false;
            db.execSQL("INSERT OR REPLACE INTO checkpoint VALUES(1,?,?)",new Object[]{System.currentTimeMillis(),day});
            db.setTransactionSuccessful();
            return true;
        } finally {db.endTransaction();}
    }
}
