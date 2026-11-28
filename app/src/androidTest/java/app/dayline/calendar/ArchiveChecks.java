package app.dayline.calendar;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Bundle;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Run on the isolated debug installation after taking a backup. */
public class ArchiveChecks extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            Context c=getTargetContext();
            if(!c.getPackageName().endsWith(".qa"))throw new IllegalStateException("Requires the test installation");
            Archive archive=Archive.get(c);
            JSONObject stats=archive.stats();
            if(!stats.has("last"))throw new IllegalStateException("Take an initial backup first");
            File file=File.createTempFile("export-check",".zip",c.getCacheDir());
            int rows=0, cards=0, ends=0;
            try{
                archive.export(Uri.fromFile(file));
                try(ZipInputStream zip=new ZipInputStream(new FileInputStream(file))){
                    ZipEntry entry;
                    while((entry=zip.getNextEntry())!=null){
                        BufferedReader lines=new BufferedReader(new InputStreamReader(zip,StandardCharsets.UTF_8));
                        String line;
                        while((line=lines.readLine())!=null){
                            if(entry.getName().equals("calls.jsonl")){new JSONObject(line).getLong("startMillis");rows++;}
                            else if(line.equalsIgnoreCase("BEGIN:VCARD"))cards++;
                            else if(line.equalsIgnoreCase("END:VCARD"))ends++;
                        }
                    }
                }
            }finally{file.delete();}
            int zero=0,multi=0,max=0;
            try(android.database.Cursor cursor=archive.getReadableDatabase().rawQuery("SELECT card FROM people",null)){
                while(cursor.moveToNext()){
                    int n=0;
                    try(BufferedReader reader=new BufferedReader(new InputStreamReader(new java.util.zip.GZIPInputStream(new ByteArrayInputStream(cursor.getBlob(0))),StandardCharsets.UTF_8))){
                        String l;while((l=reader.readLine())!=null)if(l.equalsIgnoreCase("BEGIN:VCARD"))n++;
                    }
                    if(n==0)zero++; if(n>1)multi++; max=Math.max(max,n);
                }
            }
            if(rows!=stats.getInt("calls") || cards!=stats.getInt("people") || cards!=ends)
                throw new AssertionError("Exported "+rows+" calls and "+cards+" complete cards (empty="+zero+", multi="+multi+", max="+max+", ends="+ends+", expected "+stats.getInt("people")+")");
            long checkpoint=stats.getLong("last");
            if(java.time.LocalDate.now().toString().equals(stats.getString("day"))){
                archive.capture(true,()->false);
                if(archive.stats().getLong("last")!=checkpoint)throw new AssertionError("Duplicate scheduled run on the same day");
            }
            int originalCount=new CallStore(c).read().getJSONArray("calls").length();
            // Simulate a historical call absent from the system provider without changing the phone log.
            SQLiteDatabase db=archive.getWritableDatabase();
            db.beginTransaction();
            try{
                JSONArray archived=new JSONArray().put(1000000000000L).put(27).put(2).put("5550100").put(1).put("US");
                db.execSQL("INSERT INTO calls VALUES(?,?)",new Object[]{"fixture",archived.toString()});
                JSONObject visible=new CallStore(c).read();
                JSONArray calls=visible.getJSONArray("calls");
                if(calls.length()!=originalCount+1)throw new AssertionError("Unexpected overlap count");
                boolean found=false;
                for(int i=0;i<calls.length();i++){
                    JSONArray row=calls.getJSONArray(i);
                    if(row.getLong(1)==1000000000000L && row.getInt(2)==27){found=true;break;}
                }
                if(!found)throw new AssertionError("Archived call missing from merged history");
            }finally{db.endTransaction();}
            result.putString("stream","Export and historical merge verified: "+rows+" calls, "+cards+" vCards.");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable e){
            result.putString("stream","Failed: "+e.getClass().getSimpleName()+" "+e.getMessage());
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
