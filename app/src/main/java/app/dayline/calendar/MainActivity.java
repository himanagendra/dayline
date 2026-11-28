package app.dayline.calendar;

import android.Manifest;
import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.widget.Toast;
import java.time.LocalDate;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.view.View;
import android.webkit.*;
import android.widget.FrameLayout;

import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

public class MainActivity extends Activity {
    private static final String HOST = "dayline.invalid";
    private WebView web;
    private FrameLayout root;
    private final java.util.concurrent.ExecutorService io=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final java.util.concurrent.atomic.AtomicBoolean writing=new java.util.concurrent.atomic.AtomicBoolean();
    private boolean pendingBackupTime;
    private final BroadcastReceiver updated=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){scheduleRefresh();}
    };
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = () -> web.evaluateJavascript("window.refreshHistory && refreshHistory()", null);
    private final ContentObserver changes = new ContentObserver(handler) {
        @Override public void onChange(boolean selfChange) { scheduleRefresh(); }
    };
    private boolean active;
    private boolean ready;
    private String restoredState;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        restoredState = saved == null ? null : saved.getString("view");
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(248,248,242));
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        web = new WebView(this);
        root.addView(web);
        setContentView(root);
        applyTheme();
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.addJavascriptInterface(new Actions(), "PhoneApp");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String path = uri.getPath();
                if ("https".equals(uri.getScheme()) && HOST.equals(uri.getHost()) && path != null) {
                    if ("/history".equals(path)) {
                        try { return json(new CallStore(MainActivity.this).read().toString()); }
                        catch (Exception e) { return json("{\"status\":\"error\"}"); }
                    }
                    if (Arrays.asList("/index.html", "/style.css", "/app.js").contains(path)) {
                        String type = path.endsWith("js") ? "application/javascript" : path.endsWith("css") ? "text/css" : "text/html";
                        try { return new WebResourceResponse(type, "utf-8", getAssets().open(path.substring(1))); }
                        catch (IOException ignored) { }
                    }
                }
                return new WebResourceResponse("text/plain", "utf-8", 404, "Missing", java.util.Collections.emptyMap(), null);
            }
            @Override public void onPageFinished(WebView view, String url) {
                ready = true;
                if (restoredState != null) {
                    web.evaluateJavascript("restoreView(" + JSONObject.quote(restoredState) + ")", null);
                    restoredState = null;
                }
            }
        });
        IntentFilter updates=new IntentFilter(DailyBackup.CHANGED);
        if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(updated,updates,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(updated,updates);
        web.loadUrl("https://" + HOST + "/index.html");
    }

    private WebResourceResponse json(String value) {
        WebResourceResponse result = new WebResourceResponse("application/json", "utf-8",
                new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8)));
        result.setResponseHeaders(java.util.Collections.singletonMap("Cache-Control", "no-store"));
        return result;
    }

    private int dialogTheme(){
        String theme=DailyBackup.prefs(this).getString("theme","grove");
        return "black".equals(theme)||"slate".equals(theme)
                ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert;
    }
    private void applyTheme(){
        String theme=DailyBackup.prefs(this).getString("theme","grove");
        boolean dark="black".equals(theme)||"slate".equals(theme);
        String color;
        switch(theme){
            case "black":color="#000000";break;
            case "slate":color="#202429";break;
            case "mono":color="#F8F8F8";break;
            case "ocean":color="#F2F7FA";break;
            case "plum":color="#FAF4F9";break;
            default:color="#F8F8F2";
        }
        int bg=Color.parseColor(color);
        root.setBackgroundColor(bg);web.setBackgroundColor(bg);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        View decor=getWindow().getDecorView();
        int flags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility(dark?decor.getSystemUiVisibility()&~flags:decor.getSystemUiVisibility()|flags);
    }
    private void notice(String text){
        runOnUiThread(()->{if(!isDestroyed())Toast.makeText(this,text,Toast.LENGTH_LONG).show();});
    }
    public class Actions {
        @JavascriptInterface public String options(){
            SharedPreferences p=DailyBackup.prefs(MainActivity.this);
            try{
                JSONObject j=Archive.get(MainActivity.this).stats();
                j.put("rtEnabled",RealtimeBackup.enabled(MainActivity.this)).put("rtLast",p.getLong("rtLast",0))
                        .put("rtRing",p.getLong("rtRing",0)).put("rtProblem",p.getString("rtProblem",""))
                        .put("rtPhone",checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED);
                return j.put("theme",p.getString("theme","grove")).put("metric",p.getString("metric","both"))
                        .put("enabled",p.getBoolean("enabled",false)).put("minute",p.getInt("minute",120))
                        .put("due",p.getBoolean("enabled",false)?DailyBackup.due(MainActivity.this):0)
                        .put("problem",p.getString("problem","")).put("writing",writing.get()).toString();
            }catch(Exception e){return "{}";}
        }
        @JavascriptInterface public void preference(String key,String value){
            boolean valid=("theme".equals(key)&&Arrays.asList("grove","mono","black","slate","ocean","plum").contains(value))||
                    ("metric".equals(key)&&Arrays.asList("both","calls","hours").contains(value));
            if(!valid)return;
            DailyBackup.prefs(MainActivity.this).edit().putString(key,value).apply();
            if("theme".equals(key))runOnUiThread(MainActivity.this::applyTheme);
        }
        @JavascriptInterface public void realtime(boolean on){
            runOnUiThread(()->{
                if(!on){RealtimeBackup.configure(MainActivity.this,false);scheduleRefresh();return;}
                if(!RealtimeBackup.canRead(MainActivity.this)){
                    notice("Allow call-log access, then turn on real-time backup.");
                    permissions(false);
                    return;
                }
                RealtimeBackup.configure(MainActivity.this,true);
                if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},2);
                scheduleRefresh();
            });
        }
        @JavascriptInterface public void backupTime(){
            runOnUiThread(()->{
                if(!canBackup()){pendingBackupTime=true;permissions(false);return;}
                int value=DailyBackup.prefs(MainActivity.this).getInt("minute",120);
                new TimePickerDialog(MainActivity.this,dialogTheme(),(picker,h,m)->{
                    DailyBackup.configure(MainActivity.this,true,h*60+m);scheduleRefresh();
                },value/60,value%60,android.text.format.DateFormat.is24HourFormat(MainActivity.this)).show();
            });
        }
        @JavascriptInterface public void disableBackup(){
            runOnUiThread(()->{DailyBackup.configure(MainActivity.this,false,DailyBackup.prefs(MainActivity.this).getInt("minute",120));scheduleRefresh();});
        }
        @JavascriptInterface public void backupNow(){
            if(!canBackup()){permissions(false);return;}
            if(!writing.compareAndSet(false,true))return;
            runOnUiThread(MainActivity.this::scheduleRefresh);
            io.execute(()->{
                try{
                    Archive.get(MainActivity.this).capture(false,()->false);
                    DailyBackup.prefs(MainActivity.this).edit().remove("problem").apply();
                    notice("Call history and contacts backed up.");
                }catch(Exception e){
                    DailyBackup.prefs(MainActivity.this).edit().putString("problem","Backup could not finish. Check permissions and free storage, then try again.").apply();
                    notice("Backup could not finish.");
                }finally{
                    writing.set(false);
                    sendBroadcast(new Intent(DailyBackup.CHANGED).setPackage(getPackageName()));
                }
            });
        }
        @JavascriptInterface public void shareApp(){
            runOnUiThread(()->{
                Intent share=new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT,"Download Dayline")
                        .putExtra(Intent.EXTRA_TEXT,"https://github.com/himanagendra/dayline/releases/latest/download/Dayline.apk");
                startActivity(Intent.createChooser(share,"Share Dayline"));
            });
        }
        @JavascriptInterface public void exportCopy(){
            runOnUiThread(()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip").putExtra(Intent.EXTRA_TITLE,"Dayline-"+LocalDate.now()+".zip"),7));
        }
        @JavascriptInterface public void permissions(boolean contactsOnly) {
            runOnUiThread(() -> {
                ArrayList<String> needed = new ArrayList<>();
                if (!contactsOnly) missing(needed, Manifest.permission.READ_CALL_LOG);
                missing(needed, Manifest.permission.READ_CONTACTS);
                if (needed.isEmpty()) { scheduleRefresh(); return; }
                boolean blocked = false;
                for (String p : needed) {
                    if (getPreferences(0).getBoolean(p, false) && !shouldShowRequestPermissionRationale(p)) blocked = true;
                    getPreferences(0).edit().putBoolean(p, true).apply();
                }
                if (blocked) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                else requestPermissions(needed.toArray(new String[0]), 1);
            });
        }
        @JavascriptInterface public void saveView(String value) { viewState = value; }
    }
    private boolean canBackup(){
        return checkSelfPermission(Manifest.permission.READ_CALL_LOG)==PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED;
    }
    @Override protected void onActivityResult(int code,int result,Intent intent){
        super.onActivityResult(code,result,intent);
        if(code==7 && result==RESULT_OK && intent!=null && intent.getData()!=null){
            Uri uri=intent.getData();
            io.execute(()->{
                try{Archive.get(this).export(uri);notice("Backup copy saved.");}
                catch(Exception e){notice("Could not finish exporting the backup. Please try again.");}
            });
        }
    }
    private volatile String viewState;
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("view", viewState);
    }
    private void missing(ArrayList<String> list, String p) {
        if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) list.add(p);
    }
    private void observe() {
        getContentResolver().unregisterContentObserver(changes);
        if (!active) return;
        try {
            if (checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED)
                getContentResolver().registerContentObserver(CallLog.Calls.CONTENT_URI, true, changes);
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
                getContentResolver().registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, changes);
        } catch (SecurityException ignored) { }
    }
    private void scheduleRefresh() {
        handler.removeCallbacks(refresh);
        if (ready && active) handler.postDelayed(refresh, 180);
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        observe(); scheduleRefresh();
    }
    @Override protected void onResume() { super.onResume(); active = true; DailyBackup.ensure(this,false);RealtimeBackup.ensure(this,true);
        if(pendingBackupTime && canBackup()){pendingBackupTime=false;new Actions().backupTime();} observe(); scheduleRefresh(); }
    @Override protected void onPause() {
        active = false; handler.removeCallbacks(refresh); observe(); super.onPause();
    }
    @Override public void onBackPressed() {
        web.evaluateJavascript("window.goBack ? goBack() : false", result -> {
            if (!"true".equals(result)) super.onBackPressed();
        });
    }
    @Override protected void onDestroy() { unregisterReceiver(updated);io.shutdown();web.destroy(); super.onDestroy(); }
}
