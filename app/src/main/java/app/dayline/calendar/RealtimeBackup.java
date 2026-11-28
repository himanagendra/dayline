package app.dayline.calendar;

import android.Manifest;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.app.job.JobWorkItem;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RealtimeBackup extends JobService {
    private static final int WATCH_A=72351, WATCH_B=72352, SYNC=72353, RECOVERY=72354;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private AtomicBoolean running;
    static boolean enabled(Context c){ return DailyBackup.prefs(c).getBoolean("realtime",false); }
    static boolean canRead(Context c){
        return c.checkSelfPermission(Manifest.permission.READ_CALL_LOG)==PackageManager.PERMISSION_GRANTED;
    }
    private static JobInfo.Builder job(Context c,int id){
        return new JobInfo.Builder(id,new ComponentName(c,RealtimeBackup.class));
    }
    private static void requireScheduled(int result){
        if(result!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Scheduling failed");
    }
    private static void watch(Context c,int id){
        // Providers notify either the authority, its calls collection, or an individual row.
        JobInfo.TriggerContentUri changes=new JobInfo.TriggerContentUri(Uri.parse("content://call_log"),
                JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS);
        requireScheduled(c.getSystemService(JobScheduler.class).schedule(job(c,id).addTriggerContentUri(changes)
                .setTriggerContentUpdateDelay(500).setTriggerContentMaxDelay(1500).build()));
    }
    private static void enqueue(Context c){
        requireScheduled(c.getSystemService(JobScheduler.class).enqueue(job(c,SYNC)
                .setOverrideDeadline(0).setBackoffCriteria(30000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build(),
                new JobWorkItem(new Intent())));
    }
    private static void problem(Context c,String message){DailyBackup.prefs(c).edit().putString("rtProblem",message).apply();}
    static void ensure(Context c,boolean catchUp){
        if(!enabled(c))return;
        try{
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            if(scheduler.getPendingJob(RECOVERY)==null)
                requireScheduled(scheduler.schedule(job(c,RECOVERY).setPeriodic(6*60*60*1000L).setPersisted(true).build()));
            if(scheduler.getPendingJob(WATCH_A)==null && scheduler.getPendingJob(WATCH_B)==null){
                watch(c,WATCH_A);
                catchUp=true;
            }
            if(catchUp && canRead(c))enqueue(c);
        }catch(RuntimeException failure){problem(c,"Android could not schedule a check. Reopen Dayline to retry.");}
    }
    static void configure(Context c,boolean on){
        DailyBackup.prefs(c).edit().putBoolean("realtime",on).remove("rtProblem").commit();
        c.getPackageManager().setComponentEnabledSetting(new ComponentName(c,PhoneEvents.class),
                on?PackageManager.COMPONENT_ENABLED_STATE_ENABLED:PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        if(on){ensure(c,true);return;}
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        for(int id:new int[]{WATCH_A,WATCH_B,SYNC,RECOVERY})scheduler.cancel(id);
    }
    public static final class PhoneEvents extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent intent){
            if(!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())||!enabled(c))return;
            // Ring time is a device observation. Only the system log supplies call identity and duration.
            if(TelephonyManager.EXTRA_STATE_RINGING.equals(intent.getStringExtra(TelephonyManager.EXTRA_STATE)))
                DailyBackup.prefs(c).edit().putLong("rtRing",System.currentTimeMillis()).apply();
            ensure(c,true);
        }
    }
    @Override public boolean onStartJob(JobParameters p){
        if(!enabled(this))return false;
        int id=p.getJobId();
        if(id==RECOVERY){ensure(this,true);return false;}
        if(id==WATCH_A||id==WATCH_B){
            try{
                // Arm the next watch before taking a snapshot so concurrent writes are observed.
                watch(this,id==WATCH_A?WATCH_B:WATCH_A);
                enqueue(this);
            }catch(RuntimeException failure){problem(this,"Call-log monitoring needs attention. Reopen Dayline to retry.");}
            return false;
        }
        AtomicBoolean cancelled=new AtomicBoolean();
        running=cancelled;
        worker.execute(()->drain(p,cancelled));
        return true;
    }
    private void drain(JobParameters p,AtomicBoolean cancelled){
        try{
            while(!cancelled.get() && enabled(this)){
                ArrayList<JobWorkItem> items=new ArrayList<>();
                JobWorkItem item;
                while((item=p.dequeueWork())!=null)items.add(item);
                if(items.isEmpty())return; // dequeueWork completes an empty queue automatically.
                if(!canRead(this)){
                    problem(this,"Allow call-log access to resume real-time backup.");
                }else{
                    if(!Archive.get(this).captureCalls(()->cancelled.get()||!enabled(this)))return;
                    SharedPreferences prefs=DailyBackup.prefs(this);
                    prefs.edit().putLong("rtLast",System.currentTimeMillis()).remove("rtProblem").apply();
                }
                if(cancelled.get())return;
                for(JobWorkItem done:items)p.completeWork(done);
                sendBroadcast(new Intent(DailyBackup.CHANGED).setPackage(getPackageName()));
            }
        }catch(Exception failure){
            if(cancelled.get()||!enabled(this))return;
            problem(this,"Could not finish saving calls. Android will retry.");
            main.post(()->{if(!cancelled.get())jobFinished(p,true);});
        }
    }
    @Override public boolean onStopJob(JobParameters p){
        if(p.getJobId()==SYNC && running!=null)running.set(true);
        return enabled(this);
    }
    @Override public void onDestroy(){worker.shutdown();super.onDestroy();}
}
