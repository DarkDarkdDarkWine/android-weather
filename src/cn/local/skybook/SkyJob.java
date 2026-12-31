package cn.local.skybook;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.util.Log;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

public final class SkyJob extends JobService {
    private static final String TAG="SkyRefresh";
    private final Map<Integer,Run> running=new HashMap<>();
    private static final Object fetchLock=new Object();

    public static final class Restore extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent i){
            boolean replaced=Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction());
            if(!replaced && !Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()))return;
            Weather.City selected=Store.selected(c);
            if(selected==null)return;
            Store.schedule(c);
            Weather last=Store.read(c,selected);
            // If a preceding build has just refreshed this city, reuse the data.
            long bg=Store.p(c).getLong("lastBg"+Store.key(selected),0);
            if((replaced && (bg==0 || Store.due(last,10*Store.MIN))) || Store.due(last,Store.INTERVAL))
                Store.request(c,replaced);
            SkyWidget.refresh(c);
        }
    }

    private final class Run implements Runnable {
        final JobParameters p;
        final int id;
        volatile boolean stopped;
        Future<?> task;
        Run(JobParameters p){this.p=p;this.id=p.getJobId();}
        boolean active(){return !stopped && !Thread.currentThread().isInterrupted();}
        @Override public void run(){
            boolean ok=false;
            try {
                synchronized(fetchLock){
                    if(!active())return;
                    ok=update();
                }
            }catch(Exception e){Log.w(TAG,"worker failed "+e.getClass().getSimpleName());}
            finally{
                if(!stopped){
                    final boolean success=ok;
                    getMainExecutor().execute(()->{
                        if(running.get(id)!=this || stopped)return;
                        running.remove(id);
                        int misses=success?0:Store.p(SkyJob.this).getInt("miss"+id,0)+1;
                        boolean retry=misses>0&&misses<=2;
                        Store.p(SkyJob.this).edit().putInt("miss"+id,retry?misses:0).apply();
                        Log.i(TAG,"finished job="+id+" success="+success+" retry="+retry);
                        jobFinished(p,retry);
                    });
                }
            }
        }
        boolean fetchCity(Weather.City a,boolean main){
            String k=Store.key(a);
            try {
                // Network access can change between job dispatch and the first request.
                ConnectivityManager cm=getSystemService(ConnectivityManager.class);
                NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());
                if(n==null||!n.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
                    throw new java.io.IOException("offline");
                Weather fresh=Store.fetch(a);
                synchronized(Store.class){
                    if(!active())return false;
                    if(!Store.contains(SkyJob.this,k))return true;
                    if(!Store.put(SkyJob.this,fresh))throw new java.io.IOException("weather cache");
                    if(main){
                        int reason=id==Store.PERIODIC?1:p.getExtras().getBoolean("replace",false)?2:3;
                        Store.p(SkyJob.this).edit().putLong("lastBg"+k,fresh.stamp)
                            .putInt("bgReason"+k,reason).remove("lastFail"+k).commit();
                        Log.i(TAG,"weather stored in background job="+id);
                    }
                }
                return true;
            }catch(Exception e){
                if(active() && main){
                    if(!Store.recordFailure(SkyJob.this,k))return true;
                    Log.w(TAG,"weather not fetched "+e.getClass().getSimpleName());
                }
                return false;
            }
        }
        boolean update() throws InterruptedException,ExecutionException,TimeoutException {
            Context c=SkyJob.this;
            long ticket=Store.revision();
            Weather.City selected=Store.selected(c);
            if(selected==null)return true;
            boolean following=Store.following(c);
            boolean moved=false;
            if(following){
                if(!LocationFix.allowed(c,true)){
                    Log.i(TAG,"background location not allowed; keeping last forecast");
                    return updateOthers(Store.key(selected));
                }
                Log.i(TAG,"locating before weather job="+id);
                CompletableFuture<Weather.City> request=LocationFix.request(c);
                Weather.City fix;
                try { fix=request.get(30,TimeUnit.SECONDS); }
                finally { request.cancel(false); }
                if(!active() || ticket!=Store.revision())return true;
                if(fix==null){
                    Store.p(c).edit().putBoolean("bgLocationMissed",true).apply();
                    Log.w(TAG,"location unavailable; keeping last forecast");
                    updateOthers(Store.key(selected));
                    return false;
                }
                synchronized(Store.class){
                    if(!active() || !Store.followIfCurrent(c,ticket,fix))return true;
                    moved=!Store.key(selected).equals(Store.key(fix));
                    selected=Store.selected(c);
                    ticket=Store.revision();
                    Store.p(c).edit().remove("bgLocationMissed").apply();
                }
                Log.i(TAG,"location ready job="+id+" moved="+moved);
            }
            String key=Store.key(selected);
            boolean replace=p.getExtras().getBoolean("replace",false);
            Weather data=Store.read(c,selected);
            boolean firstFollow=following && Store.p(c).getLong("lastBg"+key,0)==0;
            boolean due=moved || firstFollow || replace || Store.due(data,10*Store.MIN);
            if(!active())return false;
            if(ticket!=Store.revision())return true;
            if(due)Log.i(TAG,"fetching weather job="+id);
            boolean ok=!due || fetchCity(selected,true);
            if(!active())return false;
            if(ticket!=Store.revision())return true;
            if(ok){
                try{digest(SkyJob.this,Store.current(SkyJob.this));}
                catch(RuntimeException denied){Log.w(TAG,"notification unavailable");}
            }
            boolean pushed=SkyWidget.refresh(SkyJob.this);
            if(pushed && ok && due)Log.i(TAG,"widget refresh complete job="+id);
            // The warning service can still be available if the forecast request failed.
            boolean warningsOk=!active() || !Store.p(c).getBoolean(Warnings.ENABLED,false)
                || Warnings.check(c,ticket,false);
            return ok && pushed && updateOthers(key) && warningsOk;
        }
        boolean updateOthers(String key){
            if(id==Store.PERIODIC){
                boolean changed=false;
                for(Weather.City a:Store.cities(SkyJob.this)){
                    if(!active())return false;
                    if(Store.key(a).equals(key))continue;
                    if(Store.due(Store.read(SkyJob.this,a),60*Store.MIN))
                        changed|=fetchCity(a,false);
                }
                if(changed && active())SkyWidget.refresh(SkyJob.this);
            }
            return true;
        }
    }

    @Override public boolean onStartJob(JobParameters args){
        Run job=new Run(args);
        Run previous=running.put(job.id,job);
        if(previous!=null){previous.stopped=true;previous.task.cancel(true);}
        Log.i(TAG,"started job="+job.id);
        job.task=Store.IO.submit(job);
        return true;
    }
    @Override public boolean onStopJob(JobParameters args){
        Run job=running.remove(args.getJobId());
        if(job!=null){job.stopped=true;job.task.cancel(true);}
        return Store.selected(this)!=null;
    }
    static void digest(Context c,Weather w){
        if(!Store.p(c).getBoolean("digest",false) || w==null || w.days.size()<2)return;
        ZonedDateTime now=ZonedDateTime.now(ZoneId.of(w.zone));int hour=now.getHour();
        if(!((hour>=7&&hour<11)||(hour>=19&&hour<22)))return;
        boolean today=hour<12;
        String key=now.toLocalDate().toString()+(today?"am":"pm");
        if(key.equals(Store.p(c).getString("sent","")))return;
        NotificationManager m=c.getSystemService(NotificationManager.class);
        if(!m.areNotificationsEnabled())return;
        m.createNotificationChannel(new NotificationChannel("forecast","早晚天气",NotificationManager.IMPORTANCE_DEFAULT));
        Weather.Day d=w.days.get(today?0:1);
        PendingIntent pi=PendingIntent.getActivity(c,21,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        m.notify(97,new Notification.Builder(c,"forecast").setSmallIcon(R.drawable.notify)
            .setContentTitle(w.city.name+" · "+(today?"今天":"明天")+"  "+Look.desc(d.code))
            .setContentText(Look.range(d)+"    降水概率 "+Look.pc(d.rain))
            .setContentIntent(pi).setAutoCancel(true).build());
        Store.p(c).edit().putString("sent",key).apply();
    }
}
