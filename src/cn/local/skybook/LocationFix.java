package cn.local.skybook;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** One bounded fix per refresh, shared by the visible app and scheduled jobs. */
final class LocationFix implements LocationListener {
    private final Context context;
    private final LocationManager manager;
    private final boolean precise;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final CompletableFuture<Weather.City> result = new CompletableFuture<>();
    private final Runnable timeout = () -> result.complete(null);
    private Location recent;
    private boolean resolving;

    static boolean allowed(Context c, boolean background) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            && (!background || Build.VERSION.SDK_INT < 29 ||
                c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED);
    }

    static boolean precise(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private LocationFix(Context c) {
        context = c.getApplicationContext();
        manager = context.getSystemService(LocationManager.class);
        precise = precise(context);
    }

    static CompletableFuture<Weather.City> request(Context c) {
        LocationFix fix = new LocationFix(c);
        fix.result.whenComplete((city, error) -> fix.ui.post(fix::stop));
        fix.ui.post(fix::start);
        return fix.result;
    }

    private void start() {
        if (result.isDone()) return;
        boolean listening = false;
        Location newest = null;
        List<String> providers = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) providers.add(LocationManager.FUSED_PROVIDER);
        providers.add(LocationManager.NETWORK_PROVIDER);
        if (precise) providers.add(LocationManager.GPS_PROVIDER);
        for (String provider : providers) {
            try {
                if (manager == null || !manager.isProviderEnabled(provider)) continue;
                manager.requestLocationUpdates(provider, 0L, 0f, this, Looper.getMainLooper());
                listening = true;
                Location last = manager.getLastKnownLocation(provider);
                if (last != null && (newest == null || last.getElapsedRealtimeNanos() > newest.getElapsedRealtimeNanos()))
                    newest = last;
            } catch (RuntimeException unavailable) { /* Try the other provider. */ }
        }
        if (!listening) { result.complete(null); return; }
        ui.postDelayed(timeout, 20000);
        if (newest != null) onLocationChanged(newest);
    }

    private void stop() {
        ui.removeCallbacksAndMessages(null);
        try { if (manager != null) manager.removeUpdates(this); } catch (RuntimeException ignored) {}
    }

    static boolean fresh(Location fix, long now, boolean precise) {
        long age = now - fix.getElapsedRealtimeNanos();
        return fix.getElapsedRealtimeNanos() > 0 && age >= 0 && age <= TimeUnit.MINUTES.toNanos(precise ? 2 : 10)
            && Math.abs(fix.getLatitude()) <= 90 && Math.abs(fix.getLongitude()) <= 180;
    }

    @Override public void onLocationChanged(Location fix) {
        long now = SystemClock.elapsedRealtimeNanos();
        if (resolving || result.isDone() || !fresh(fix, now, precise)) return;
        if (recent != null && fix.getElapsedRealtimeNanos() <= recent.getElapsedRealtimeNanos()) return;
        // Coarse providers can be throttled to one sample every ten minutes.
        // Give a live update priority over the initial cached callback.
        if (now - fix.getElapsedRealtimeNanos() <= TimeUnit.SECONDS.toNanos(10)
                && (!precise || (fix.hasAccuracy() && fix.getAccuracy() <= 200))) {
            resolve(fix);
        } else {
            if (recent == null) ui.postDelayed(() -> {
                if (!result.isDone() && fresh(recent, SystemClock.elapsedRealtimeNanos(), precise)) resolve(recent);
                else recent = null;
            }, 4500);
            recent = fix;
        }
    }

    private void resolve(Location fix) {
        resolving = true;
        stop();
        android.util.Log.i("SkyRefresh", "location resolved precisePermission=" + precise
            + " ageSeconds=" + TimeUnit.NANOSECONDS.toSeconds(SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos()));
        double lat = Math.round(fix.getLatitude() * 100d) / 100d;
        double lon = Math.round(fix.getLongitude() * 100d) / 100d;
        Weather.City previous = Store.selected(context);
        if (Store.following(context) && previous != null && previous.lat == lat && previous.lon == lon
                && !previous.name.endsWith("附近") && !previous.name.equals("当前位置")) {
            result.complete(previous);
            return;
        }
        // A missing or slow geocoder must never send the forecast back to the old coordinates.
        ui.postDelayed(() -> result.complete(new Weather.City("当前位置", "", lat, lon)), 6000);
        Store.IO.execute(() -> {
            Weather.init(context);
            Weather.City nearby = Weather.nearby(lat, lon);
            if (result.isDone()) return;
            ui.postDelayed(() -> result.complete(nearby), 4500);
            Weather.City city = reverse(lat, lon);
            ui.post(() -> result.complete(city == null ? nearby : city));
        });
    }

    @Override public void onProviderDisabled(String name) {}
    @Override public void onProviderEnabled(String name) {}
    @Override public void onStatusChanged(String name, int state, Bundle extras) {}

    @SuppressWarnings("deprecation")
    private Weather.City reverse(double lat, double lon) {
        try {
            if (!Geocoder.isPresent()) return null;
            List<Address> found = new Geocoder(context, Locale.CHINA).getFromLocation(lat, lon, 1);
            if (found == null || found.isEmpty()) return null;
            Address place = found.get(0);
            String name = null;
            for (String part : new String[]{place.getSubLocality(), place.getSubAdminArea(), place.getLocality()}) {
                if (part != null && part.matches(".+(区|县|旗)$")) { name = part; break; }
            }
            if (name == null) name = place.getLocality();
            if (name == null) name = place.getSubAdminArea();
            if (name == null) name = place.getAdminArea();
            if (name == null || name.trim().isEmpty()) return null;
            String region = "";
            for (String part : new String[]{place.getAdminArea(), place.getLocality()}) {
                if (part != null && !part.isEmpty() && !part.equals(name) && !part.equals(region))
                    region += (region.isEmpty() ? "" : " · ") + part;
            }
            if (region.isEmpty() && place.getCountryName() != null) region = place.getCountryName();
            return new Weather.City(name, region, lat, lon);
        } catch (Exception ignored) { return null; }
    }
}
