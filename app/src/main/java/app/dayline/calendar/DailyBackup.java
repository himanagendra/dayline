package app.dayline.calendar;

import android.app.job.*;
import android.content.*;
import android.os.Handler;
import android.os.Looper;

import java.time.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class DailyBackup extends JobService {
    static final int FIRST=72341, SECOND=72342;
    static final String CHANGED="app.dayline.calendar.ARCHIVE_UPDATED";
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private AtomicBoolean stopped;

    static SharedPreferences prefs(Context c){return c.getSharedPreferences("dayline",MODE_PRIVATE);}
    static LocalDateTime wallTime(Context c, LocalDate date){
        int minute=prefs(c).getInt("minute",120);
        return date.atTime(minute/60,minute%60);
    }
    static void configure(Context c, boolean enabled, int minute){
        SharedPreferences p=prefs(c);
        LocalDateTime now=LocalDateTime.now();
        LocalDate date=now.toLocalDate();
        if(!date.atTime(minute/60,minute%60).isAfter(now))date=date.plusDays(1);
        p.edit().putBoolean("enabled",enabled).putInt("minute",minute).putString("dueDay",date.toString())
                .putLong("revision",p.getLong("revision",0)+1).remove("problem").commit();
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        jobs.cancel(FIRST);jobs.cancel(SECOND);
        if(enabled)schedule(c,FIRST);
    }
    static long due(Context c){
        LocalDate date=LocalDate.parse(prefs(c).getString("dueDay",LocalDate.now().toString()));
        return wallTime(c,date).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    static void ensure(Context c, boolean clockChanged){
        if(!prefs(c).getBoolean("enabled",false))return;
        JobScheduler j=c.getSystemService(JobScheduler.class);
        if(clockChanged){j.cancel(FIRST);j.cancel(SECOND);}
        if(j.getPendingJob(FIRST)==null && j.getPendingJob(SECOND)==null)schedule(c,FIRST);
    }
    private static void schedule(Context c,int id){
        long delay=Math.max(0,due(c)-System.currentTimeMillis());
        JobInfo info=new JobInfo.Builder(id,new ComponentName(c,DailyBackup.class))
                .setPersisted(true).setMinimumLatency(delay).setOverrideDeadline(delay+60000)
                .setBackoffCriteria(15*60000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build();
        if(c.getSystemService(JobScheduler.class).schedule(info)!=JobScheduler.RESULT_SUCCESS)
            prefs(c).edit().putString("problem","Android could not schedule the backup. Reopen Dayline to retry.").apply();
    }
    @Override public boolean onStartJob(JobParameters job){
        if(!prefs(this).getBoolean("enabled",false))return false;
        final long revision=prefs(this).getLong("revision",0);
        final AtomicBoolean cancel=new AtomicBoolean();
        stopped=cancel;
        worker.execute(()->{
            boolean success=false;
            boolean dueNow=System.currentTimeMillis()>=due(this);
            try{
                success=!dueNow || Archive.get(this).capture(true,()->cancel.get() || prefs(this).getLong("revision",0)!=revision);
            }catch(Exception e){
                prefs(this).edit().putString("problem","Backup could not finish. Check Call logs and Contacts permissions and available storage. Android will retry.").apply();
            }
            final boolean done=success;
            main.post(()->{
                if(cancel.get() || prefs(this).getLong("revision",0)!=revision)return;
                if(done && dueNow)prefs(this).edit().putString("dueDay",LocalDate.now().plusDays(1).toString()).remove("problem").commit();
                jobFinished(job,!done);
                if(done)schedule(this,job.getJobId()==FIRST?SECOND:FIRST);
                sendBroadcast(new Intent(CHANGED).setPackage(getPackageName()));
            });
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters job){
        if(stopped!=null)stopped.set(true);
        return prefs(this).getBoolean("enabled",false);
    }
    @Override public void onDestroy(){worker.shutdown();super.onDestroy();}

    public static class Reschedule extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent i){ensure(c,true);RealtimeBackup.ensure(c,true);}
    }
}
