package cn.local.skybook;

import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.location.Location;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Runs as an isolated app_process. No application, location service, network or disk preferences. */
public final class FollowTest extends ContextWrapper {
    private final Prefs prefs = new Prefs();

    private FollowTest() { super(null); }
    @Override public SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
    @Override public String getSystemServiceName(Class<?> service) { return null; }
    @Override public Object getSystemService(String name) { return null; }

    private static final class Prefs implements SharedPreferences {
        final Map<String,Object> data = new HashMap<>();
        public Map<String,?> getAll() { return new HashMap<>(data); }
        public boolean contains(String k) { return data.containsKey(k); }
        public String getString(String k, String d) { return (String)data.getOrDefault(k,d); }
        public boolean getBoolean(String k, boolean d) { return (boolean)data.getOrDefault(k,d); }
        public long getLong(String k, long d) { return (long)data.getOrDefault(k,d); }
        public int getInt(String k, int d) { return (int)data.getOrDefault(k,d); }
        public float getFloat(String k, float d) { throw new UnsupportedOperationException(); }
        public Set<String> getStringSet(String k, Set<String> d) { throw new UnsupportedOperationException(); }
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        public Editor edit() {
            return new Editor() {
                final Map<String,Object> changes = new HashMap<>();
                public Editor putString(String k, String v) { changes.put(k,v); return this; }
                public Editor putBoolean(String k, boolean v) { changes.put(k,v); return this; }
                public Editor putLong(String k, long v) { changes.put(k,v); return this; }
                public Editor putInt(String k, int v) { changes.put(k,v); return this; }
                public Editor putFloat(String k, float v) { throw new UnsupportedOperationException(); }
                public Editor putStringSet(String k, Set<String> v) { throw new UnsupportedOperationException(); }
                public Editor remove(String k) { changes.put(k,null); return this; }
                public Editor clear() { throw new UnsupportedOperationException(); }
                public boolean commit() { apply(); return true; }
                public void apply() {
                    changes.forEach((k,v) -> { if (v==null) data.remove(k); else data.put(k,v); });
                    changes.clear();
                }
            };
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) { System.err.println("FAIL " + message); System.exit(1); }
    }

    private static Weather sample(Weather.City city) throws Exception {
        return Weather.parse("{\"city\":" + city.json() + ",\"stamp\":" + System.currentTimeMillis()
            + ",\"forecast\":{\"timezone\":\"Asia/Shanghai\",\"utc_offset_seconds\":28800,"
            + "\"current\":{\"temperature_2m\":22,\"weather_code\":0,\"is_day\":1},"
            + "\"hourly\":{\"time\":[1735689600],\"temperature_2m\":[22]},"
            + "\"daily\":{\"time\":[1735689600],\"temperature_2m_min\":[17],\"temperature_2m_max\":[24]}}}");
    }

    private void expect(Weather.City city, boolean following, int count) {
        Weather.City selected = Store.selected(this);
        check(selected != null && Store.key(city).equals(Store.key(selected))
            && city.name.equals(selected.name), "expected " + city.name);
        check(Store.following(this) == following, "following should be " + following);
        check(Store.cities(this).size() == count, "expected " + count + " distinct cities");
    }

    public static void main(String[] args) throws Exception {
        Weather.City fixed = new Weather.City("福田区", "深圳市", 22.52, 114.06);
        Weather.City old = new Weather.City("光明区", "深圳市", 22.77, 113.93);
        Weather.City next = new Weather.City("罗湖区", "深圳市", 22.55, 114.13);
        FollowTest c = new FollowTest();
        Store.choose(c, fixed);
        c.expect(fixed, false, 1);
        Store.follow(c, old);
        c.expect(old, true, 2);
        Weather stale = sample(old);
        check(Store.put(c, stale), "cache first fix");
        String key = Store.key(old);
        c.prefs.edit().putLong("lastBg"+key,1).putLong("lastFail"+key,2).putInt("bgReason"+key,3).apply();

        FollowTest restored = new FollowTest();
        restored.prefs.data.putAll(c.prefs.getAll());
        restored.expect(old, true, 2);
        Store.follow(restored, next);
        restored.expect(next, true, 2);
        check(Store.current(restored) == null && Store.read(restored,old) == null, "stale weather visible");
        for (String prefix : new String[]{"weather","lastBg","lastFail","bgReason"})
            check(!restored.prefs.contains(prefix+key), "stale record " + prefix);
        check(!Store.put(restored, stale), "late response restored old weather");
        check(Store.put(restored, sample(next)), "cache next fix");
        check(Store.current(restored).city.name.equals(next.name), "wrong widget weather");
        Store.delete(restored, next);
        restored.expect(fixed, false, 1);
        check(Store.read(restored,next) == null, "deleted location still cached");

        Store.choose(restored, old);
        check(Store.put(restored, stale), "cache favorite");
        Store.follow(restored, new Weather.City("定位光明", "深圳市", old.lat, old.lon));
        restored.expect(old, true, 2);
        Store.follow(restored, next);
        restored.expect(next, true, 3);
        check(Store.contains(restored,key) && Store.read(restored,old) != null, "lost matching favorite");
        Store.choose(restored, fixed);
        restored.expect(fixed, false, 2);
        Store.follow(restored, next);
        Store.delete(restored, old);
        restored.expect(next, true, 2);
        Store.choose(restored, next);
        restored.expect(next, false, 2);
        Store.follow(restored, old);
        restored.expect(old, true, 3);
        long ticket = Store.revision();
        Store.choose(restored, fixed);
        check(!Store.followIfCurrent(restored, ticket, next), "late location overrode manual choice");
        restored.expect(fixed, false, 2);
        Store.follow(restored, old);
        ticket = Store.revision();
        check(Store.followIfCurrent(restored, ticket, next), "new district ignored");
        check(!Store.followIfCurrent(restored, ticket, old), "late fix reverted district");
        restored.expect(next, true, 2);

        Location fix = new Location("network");
        long now = 1_000_000_000_000L;
        fix.setElapsedRealtimeNanos(now - 300_000_000_000L);
        check(LocationFix.fresh(fix, now, false), "system coarse fix unusable between 10-minute updates");
        check(!LocationFix.fresh(fix, now, true), "old precise fix accepted");
        fix.setElapsedRealtimeNanos(now - 2_000_000_000L);
        check(LocationFix.fresh(fix, now, true), "live precise fix rejected");
        fix.setElapsedRealtimeNanos(now - 720_000_000_000L);
        check(!LocationFix.fresh(fix, now, false), "expired coarse fix accepted");
        fix.setElapsedRealtimeNanos(now + 1);
        check(!LocationFix.fresh(fix, now, false), "future fix accepted");
        System.out.println("PASS FollowTest");
        AlertAreasTest.run();
        System.out.println("PASS AlertAreasTest");
        WarningFeedTest.run();
        WarningsTest.run(new FollowTest());
    }
}
