package cn.local.skybook;
import android.content.*;
import android.app.job.*;
import java.util.*;
import org.json.*;
import java.util.concurrent.*;

final class Store {
    static final ExecutorService IO=Executors.newFixedThreadPool(4);
    private static final ConcurrentHashMap<String,Weather> MEMORY=new ConcurrentHashMap<>();
    static SharedPreferences p(Context c){return c.getSharedPreferences("sky",0);}
    static int theme(Context c){return p(c).getInt("theme",0);}
    static int mode(Context c,int cell){return p(c).getInt("layout"+cell,0);}
    static int widgetTheme(Context c){return theme(c);}
    static String key(Weather.City a){return Math.round(a.lat*100)+"_"+Math.round(a.lon*100);}
    static List<Weather.City> cities(Context c){
        List<Weather.City> list=new ArrayList<>();
        try{
            JSONArray a=new JSONArray(p(c).getString("cities","[]"));
            for(int i=0;i<a.length();i++){
                Weather.City city=Weather.City.parse(a.getString(i));
                if(city!=null)list.add(city);
            }
        } catch(Exception ignored){}
        return list;
    }
    private static void saveCities(SharedPreferences.Editor edit,List<Weather.City> list){
        JSONArray a=new JSONArray();for(Weather.City city:list)a.put(city.json());
        edit.putString("cities",a.toString());
    }
    static synchronized Weather.City selected(Context c){
        List<Weather.City> list=cities(c);
        String s=p(c).getString("selected","");
        for(Weather.City city:list)if(key(city).equals(s))return city;
        return list.isEmpty()?null:list.get(0);
    }
    static boolean following(Context c){return p(c).getBoolean("follow",false);}
    private static long revision;
    static synchronized long revision(){return revision;}
    // Do not let a delayed job overwrite a new selection, even if the user switched back.
    static synchronized boolean followIfCurrent(Context c,long ticket,Weather.City a){
        if(ticket!=revision || !following(c))return false;
        Weather.City old=selected(c);
        if(old==null || !key(old).equals(key(a)) || !old.name.equals(a.name))follow(c,a);
        return true;
    }
    static void choose(Context c,Weather.City a){select(c,a,false);}
    static void follow(Context c,Weather.City a){select(c,a,true);}
    private static synchronized void select(Context c,Weather.City a,boolean follow){
        revision++;
        SharedPreferences prefs=p(c);
        SharedPreferences.Editor edit=prefs.edit();
        List<Weather.City> list=cities(c);
        String old=prefs.getString("selected",""), next=key(a);
        // Only retire a row created by tracking. A matching saved city stays a favorite.
        boolean temporary=prefs.getBoolean("locationOnly",false);
        if(temporary && !old.equals(next)){
            list.removeIf(city->key(city).equals(old));
            clearCache(edit,old);
        }
        boolean exists=false;
        for(int i=0;i<list.size();i++)if(key(list.get(i)).equals(next)){
            if(!follow || (temporary && old.equals(next)))list.set(i,a);
            exists=true;
        }
        if(!exists)list.add(a);
        saveCities(edit,list);
        if(!follow)edit.remove("bgLocationMissed");
        edit.putString("selected",next).putBoolean("follow",follow)
            .putBoolean("locationOnly",follow && (!exists || (temporary && old.equals(next)))).apply();
        Warnings.selectionChanged(c,selected(c));
        schedule(c);
    }
    private static void clearCache(SharedPreferences.Editor edit,String k){
        MEMORY.remove(k);
        edit.remove("weather"+k).remove("lastBg"+k).remove("lastFail"+k).remove("bgReason"+k);
    }
    static synchronized void delete(Context c,Weather.City a){
        List<Weather.City> list=cities(c);
        String k=key(a);
        list.removeIf(city->key(city).equals(k));
        SharedPreferences.Editor edit=p(c).edit();
        Weather.City previous=selected(c);
        boolean current=previous!=null && k.equals(key(previous));
        if(current){
            revision++;
            edit.remove("selected").remove("follow").remove("locationOnly").remove("bgLocationMissed");
        }
        saveCities(edit,list);
        clearCache(edit,k);
        edit.apply();
        if(current)Warnings.selectionChanged(c,selected(c));
        if(list.isEmpty()){
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            scheduler.cancel(PERIODIC);scheduler.cancel(ONCE);
        }
    }
    static synchronized boolean contains(Context c,String k){
        for(Weather.City a:cities(c))if(key(a).equals(k))return true;
        return false;
    }
    static synchronized boolean recordFailure(Context c,String k){
        if(!contains(c,k))return false;
        p(c).edit().putLong("lastFail"+k,System.currentTimeMillis()).commit();
        return true;
    }
    static synchronized boolean put(Context c,Weather w){
        String k=key(w.city);
        for(Weather.City a:cities(c))if(key(a).equals(k)){
            Weather previous=read(c,a);
            if(previous!=null && previous.stamp>w.stamp && previous.stamp<=System.currentTimeMillis())return true;
            // The OS can reclaim the worker process as soon as the job finishes.
            if(!p(c).edit().putString("weather"+k,w.json()).commit())return false;
            MEMORY.put(k,w);
            return true;
        }
        return false;
    }
    static synchronized Weather read(Context c,Weather.City a){
        if(a==null)return null;
        String k=key(a);Weather w=MEMORY.get(k);
        if(w!=null && w.city.name.equals(a.name))return w;
        try{
            if(w==null){
                String s=p(c).getString("weather"+k,null);if(s==null)return null;
                w=Weather.parse(s);
            }
            if(!w.city.name.equals(a.name))w=w.forCity(a);
            MEMORY.put(k,w);
        }catch(Exception ignored){return null;}
        return w;
    }
    static synchronized Weather current(Context c){return read(c,selected(c));}
    static List<Weather> cached(Context c){
        List<Weather> r=new ArrayList<>();
        for(Weather.City a:cities(c)){ Weather w=read(c,a); if(w!=null)r.add(w); }
        return r;
    }
    static final int PERIODIC=2307, ONCE=2308;
    static final long MIN=60_000L, INTERVAL=15*MIN, FLEX=5*MIN;
    static boolean due(Weather w,long age){
        if(w==null)return true;
        long now=System.currentTimeMillis();
        return w.stamp>now || now-w.stamp>=age ||
            !Look.fmt(w,w.stamp,"yyyyMMdd").equals(Look.fmt(w,now,"yyyyMMdd"));
    }
    // Upgrade any pre-1.2 schedule in place. Re-enqueueing it at every redraw
    // would postpone the next run each time the widget was shown.
    static synchronized void schedule(Context c){
        if(selected(c)==null)return;
        try{
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            JobInfo before=scheduler.getPendingJob(PERIODIC);
            if(before!=null && before.isPeriodic() && before.getIntervalMillis()==INTERVAL
                && before.getFlexMillis()==FLEX && before.isPersisted())return;
            JobInfo recurring=new JobInfo.Builder(PERIODIC,new ComponentName(c,SkyJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(2*MIN,JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setPersisted(true).setPeriodic(INTERVAL,FLEX).build();
            boolean ok=scheduler.schedule(recurring)==JobScheduler.RESULT_SUCCESS;
            p(c).edit().putBoolean("scheduleOk",ok).apply();
            android.util.Log.i("SkyRefresh",ok?"periodic scheduled":"periodic rejected");
        }catch(RuntimeException problem){
            p(c).edit().putBoolean("scheduleOk",false).apply();
            android.util.Log.w("SkyRefresh","periodic unavailable");
        }
    }
    static synchronized void request(Context c,boolean replaced){
        if(selected(c)==null)return;
        try{
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            if(!replaced && scheduler.getPendingJob(ONCE)!=null)return;
            android.os.PersistableBundle params=new android.os.PersistableBundle();
            params.putBoolean("replace",replaced);
            JobInfo job=new JobInfo.Builder(ONCE,new ComponentName(c,SkyJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setExtras(params)
                .setBackoffCriteria(2*MIN,JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .build();
            if(scheduler.schedule(job)!=JobScheduler.RESULT_SUCCESS)
                android.util.Log.w("SkyRefresh","one-time scheduling deferred");
        }catch(RuntimeException ignored){android.util.Log.w("SkyRefresh","one-time scheduling unavailable");}
    }
    static void checkWidget(Context c){
        schedule(c);
        if(due(current(c),INTERVAL))request(c,false);
    }
    private static final ConcurrentHashMap<String,FutureTask<Weather>> pending=new ConcurrentHashMap<>();
    // Share one HTTP request when opening the app as Android wakes a worker.
    static Weather fetch(Weather.City a)throws Exception{
        String k=key(a);
        FutureTask<Weather> task=new FutureTask<>(()->Weather.fetch(a));
        FutureTask<Weather> running=pending.putIfAbsent(k,task);
        if(running!=null)return running.get();
        try{task.run();return task.get();}finally{pending.remove(k,task);}
    }
}
