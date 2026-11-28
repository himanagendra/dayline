package app.dayline.calendar;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.CallLog.Calls;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.telephony.PhoneNumberUtils;
import android.telephony.TelephonyManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class CallStore {
    private final Context context;
    private final Map<String, String> numbers = new HashMap<>();
    private final Map<String, JSONObject> people = new LinkedHashMap<>();
    private final Map<String, String> formats = new HashMap<>();
    private final String region;

    CallStore(Context context) {
        this.context = context;
        TelephonyManager telephony = context.getSystemService(TelephonyManager.class);
        String iso = telephony == null ? "" : telephony.getNetworkCountryIso();
        if ((iso == null || iso.isEmpty()) && telephony != null) iso = telephony.getSimCountryIso();
        region = iso == null || iso.isEmpty() ? Locale.getDefault().getCountry() : iso.toUpperCase(Locale.ROOT);
    }

    private String numberKey(String raw, String iso) {
        if (raw.contains("@")) return raw.toLowerCase(Locale.ROOT);
        String cacheKey = iso + "|" + raw;
        return formats.computeIfAbsent(cacheKey, ignored -> {
            String normalized = PhoneNumberUtils.normalizeNumber(raw);
            String e164 = PhoneNumberUtils.formatNumberToE164(raw, iso);
            return e164 != null ? e164 : normalized.isEmpty() ? raw : normalized;
        });
    }

    private boolean granted(String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    Map<String, JSONObject> phoneContacts() throws JSONException {
        readContacts();
        return people;
    }

    // Each record contains start, seconds, direction, number, presentation and dialing region.
    Map<String, JSONArray> events() throws Exception {
        Map<String, JSONArray> result = new LinkedHashMap<>();
        Map<String, Integer> occurrences = new HashMap<>();
        String[] columns = {Calls.DATE, Calls.DURATION, Calls.TYPE, Calls.NUMBER,
                Calls.NUMBER_PRESENTATION, Calls.COUNTRY_ISO, Calls.PHONE_ACCOUNT_COMPONENT_NAME, Calls.PHONE_ACCOUNT_ID};
        try (Cursor c = queryHistory(columns)) {
            if (c == null) throw new java.io.IOException("Call history unavailable");
            while (c.moveToNext()) {
                String raw = c.isNull(3) ? "" : c.getString(3);
                String iso = c.isNull(5) || c.getString(5).isEmpty() ? region : c.getString(5).toUpperCase(Locale.ROOT);
                String identity = new JSONArray().put(c.getLong(0)).put(raw.contains("@") ? raw : PhoneNumberUtils.stripSeparators(raw))
                        .put(c.getInt(4)).put(c.getString(6)).put(c.getString(7)).toString();
                int occurrence = occurrences.merge(identity, 1, Integer::sum);
                result.put(identity + "/" + occurrence, new JSONArray().put(c.getLong(0)).put(Math.max(0,c.getLong(1)))
                        .put(c.getInt(2)).put(raw).put(c.getInt(4)).put(iso));
            }
        }
        return result;
    }

    String contactName(String id){
        JSONObject p=people.get(id);
        return p==null?null:p.optString("name");
    }
    String currentContact(JSONArray rec) throws JSONException {
        if(rec.getInt(4)!=Calls.PRESENTATION_ALLOWED)return null;
        String raw=rec.getString(3);
        String id=numbers.get(numberKey(raw,rec.getString(5)));
        return id!=null?id:numbers.get(PhoneNumberUtils.normalizeNumber(raw));
    }

    JSONObject read() throws Exception {
        JSONObject data = new JSONObject();
        boolean contacts = granted(Manifest.permission.READ_CONTACTS);
        boolean live = granted(Manifest.permission.READ_CALL_LOG);
        data.put("contacts", contacts);
        boolean failed = false;
        if (contacts) {
            try { readContacts(); }
            catch (RuntimeException problem) {
                numbers.clear(); people.clear(); data.put("contactError", true);
            }
        }
        Map<String, JSONArray> events = new LinkedHashMap<>();
        if (live) {
            try { events = events(); }
            catch (Exception e) { failed = true; }
        }
        Archive.get(context).merge(events,people);
        if ((!live || failed) && events.isEmpty()) return data.put("status",live ? "error" : "permission");
        data.put("archiveOnly", !live || failed);
        // Current contacts take precedence when a previously saved number changes owner.
        Map<String,String> archivedNumbers = new HashMap<>();
        for (JSONObject p : people.values()) {
            JSONArray phones = p.optJSONArray("numbers");
            if (phones == null) continue;
            for(int i=0;i<phones.length();i++) {
                String key=numberKey(phones.getString(i),region);
                String id=p.getString("id");
                archivedNumbers.merge(key,id,(a,b)->a.equals(b)?a:"");
            }
        }
        java.util.List<JSONArray> ordered = new java.util.ArrayList<>(events.values());
        ordered.sort((a,b)->Long.compare(b.optLong(0),a.optLong(0)));
        JSONArray calls = new JSONArray();
        for (JSONArray rec : ordered) {
            String raw=rec.getString(3);
            int presentation=rec.getInt(4);
            String id, label;
            if(presentation != Calls.PRESENTATION_ALLOWED || raw.trim().isEmpty()) {
                id="hidden:"+presentation;
                label=presentation==Calls.PRESENTATION_RESTRICTED?"Private caller":presentation==Calls.PRESENTATION_PAYPHONE?"Payphone":"Unknown caller";
            } else {
                String key=numberKey(raw,rec.getString(5));
                id=rec.optString(6,"");
                if(!people.containsKey(id) && rec.length()>7 && id.startsWith("contact:"))
                    people.put(id,new JSONObject().put("id",id).put("name",rec.getString(7)));
                if(!people.containsKey(id))id=currentContact(rec);
                if(id==null) id=archivedNumbers.get(key);
                if(id==null || id.isEmpty()) id="number:"+key;
                label=raw;
            }
            if(!people.containsKey(id)) people.put(id,new JSONObject().put("id",id).put("name",label));
            calls.put(new JSONArray().put(id).put(rec.getLong(0)).put(rec.getLong(1)).put(rec.getInt(2)));
        }
        return data.put("status","ok").put("people",new JSONArray(people.values())).put("calls",calls);
    }

    private Cursor queryHistory(String[] columns) {
        if (Build.VERSION.SDK_INT >= 37) {
            try {
                Uri uri = (Uri) Calls.class.getField("CONTENT_URI_WITH_VOIP_CALLS").get(null);
                Cursor cursor = context.getContentResolver().query(uri, columns, null, null, Calls.DATE + " DESC, " + Calls._ID + " ASC");
                if (cursor != null) return cursor;
            } catch (ReflectiveOperationException | IllegalArgumentException | SecurityException ignored) {
                // Some manufacturers only expose the standard calls collection.
            }
        }
        return context.getContentResolver().query(Calls.CONTENT_URI, columns, null, null, Calls.DATE + " DESC, " + Calls._ID + " ASC");
    }

    private void index(String key, String id) {
        if (key != null && !key.isEmpty()) numbers.merge(key, id, (a, b) -> a.equals(b) ? a : "");
    }

    private void readContacts() throws JSONException {
        String[] fields = {Phone.LOOKUP_KEY, Phone.DISPLAY_NAME_PRIMARY, Phone.NUMBER, Phone.NORMALIZED_NUMBER};
        try (Cursor c = context.getContentResolver().query(Phone.CONTENT_URI, fields, null, null, null)) {
            if (c == null) throw new IllegalStateException("Contacts unavailable");
            while (c.moveToNext()) {
                String id = "contact:" + c.getString(0);
                String raw = c.getString(2);
                if (raw == null || raw.isEmpty()) continue;
                String name = c.getString(1);
                JSONObject person = people.get(id);
                if (person == null) {
                    person = new JSONObject().put("id", id).put("name", name == null || name.isEmpty() ? raw : name)
                            .put("numbers", new JSONArray());
                    people.put(id, person);
                }
                person.getJSONArray("numbers").put(raw);
                index(c.getString(3), id);
                index(numberKey(raw, region), id);
                index(PhoneNumberUtils.normalizeNumber(raw), id);
            }
        }
    }
}
