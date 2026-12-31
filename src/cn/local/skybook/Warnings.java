package cn.local.skybook;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;
import cn.local.skybook.WarningFeed.Alert;
import cn.local.skybook.WarningFeed.Result;
import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** The selected location has its own warning cache, independent of the forecast. */
final class Warnings {
    static final String ENABLED = "warningNotifications", CHANNEL = "warnings";
    static final String ACTION = "cn.local.skybook.WARNINGS";
    private static final String PLACE = "warningPlace", ITEMS = "warningItems", SEEN = "warningSent",
        CHECKED = "warningChecked", UPDATED = "warningUpdated", FAILED = "warningFailed", UNSUPPORTED = "warningUnsupported";
    private static final int ID = 98;
    private static final long MAX_AGE = 60 * Store.MIN;

    // AlertAreas matches these two fields. A small GPS movement need not fetch the same district again.
    static String place(Weather.City city) {
        return city == null ? "" : city.name + "\n" + city.region;
    }

    static final class State {
        long checked, updated, failed;
        boolean unsupported;
        final List<Alert> alerts = new ArrayList<>();
        final List<Alert> confirmed = new ArrayList<>();

        boolean expired(long now) {
            return checked > now || now - updated >= MAX_AGE;
        }

        boolean due(long now) {
            if (failed > 0) return now < failed || now - failed >= 2 * Store.MIN;
            return checked == 0 || now < checked || (!unsupported && (expired(now) || now - checked >= 10 * Store.MIN));
        }
    }

    static State read(Context c, Weather.City city, long now) {
        State state = new State();
        SharedPreferences p = Store.p(c);
        if (city == null || !place(city).equals(p.getString(PLACE, ""))) return state;
        state.checked = p.getLong(CHECKED, 0);
        state.updated = p.getLong(UPDATED, 0);
        state.failed = p.getLong(FAILED, 0);
        state.unsupported = p.getBoolean(UNSUPPORTED, false);
        if (state.checked == 0 || state.expired(now)) return state;
        try {
            JSONArray list = new JSONArray(p.getString(ITEMS, "[]"));
            for (int i = 0; i < list.length(); i++) {
                JSONObject row = list.getJSONObject(i);
                Alert a = new Alert(row);
                long verified = row.optLong("verified", state.updated);
                if (a.sent <= now && now < a.expires && now - verified < MAX_AGE) {
                    state.alerts.add(a);
                    if (!row.has("verified")) state.confirmed.add(a);
                }
            }
        } catch (JSONException invalid) { return new State(); }
        return state;
    }

    // Serialize foreground and job checks. Never hold the selection lock across a network call.
    static synchronized boolean check(Context c, long ticket, boolean force) {
        if (ticket != Store.revision() || Thread.currentThread().isInterrupted()) return true;
        Weather.City city = Store.selected(c);
        if (city == null) return true;
        long now = System.currentTimeMillis();
        State before = read(c, city, now);
        if (force || before.due(now)) {
            try {
                String area = AlertAreas.code(c, city);
                Result result = area.isEmpty() ? null : WarningFeed.fetchResult(area, now);
                synchronized (Store.class) {
                    if (ticket != Store.revision() || Thread.currentThread().isInterrupted()) return true;
                    save(c, city, result, System.currentTimeMillis());
                }
            } catch (Exception error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                synchronized (Store.class) {
                    if (ticket != Store.revision() || Thread.currentThread().isInterrupted()) return true;
                    Store.p(c).edit().putString(PLACE, place(city)).putLong(FAILED, System.currentTimeMillis()).commit();
                    Log.w("SkyRefresh", "warning check failed " + error.getClass().getSimpleName());
                }
                return false;
            }
        }
        synchronized (Store.class) {
            if (ticket != Store.revision() || Thread.currentThread().isInterrupted()) return true;
            State current = read(c, city, System.currentTimeMillis());
            if (current.failed <= current.checked && Store.p(c).getBoolean(ENABLED, false)) post(c, city, current);
            return current.failed == 0;
        }
    }

    // null means that the place could not be mapped, never a network error.
    static void save(Context c, Weather.City city, Result result, long now) throws JSONException, IOException {
        SharedPreferences prefs = Store.p(c);
        long updated = result == null ? now : result.updated;
        if (result != null && (now - updated >= MAX_AGE || updated < prefs.getLong(UPDATED, 0)))
            throw new IOException("预警列表已过期");
        JSONArray items = new JSONArray();
        List<Alert> keep = new ArrayList<>();
        if (result != null) {
            for (Alert a : result.alerts) if (a.sent <= now && now < a.expires) {
                items.put(a.json());
                keep.add(a);
            }
            // Keep only still-listed IDs whose individual CAP download failed. Do not extend
            // their original cache lifetime or send a notification based on unverified data.
            if (!result.failedIds.isEmpty()) {
                JSONArray old = new JSONArray(prefs.getString(ITEMS, "[]"));
                for (int i = 0; i < old.length(); i++) {
                    JSONObject row = old.getJSONObject(i);
                    Alert a = new Alert(row);
                    long verified = row.optLong("verified", prefs.getLong(UPDATED, 0));
                    if (!result.failedIds.contains(a.id) || a.expires <= now || now - verified >= MAX_AGE
                            || keep.stream().anyMatch(b -> a.event.equals(b.event) && a.sender.equals(b.sender))) continue;
                    items.put(row.put("verified", verified));
                    keep.add(a);
                }
            }
        }
        cancelExcept(c, keep);
        prefs.edit().putString(PLACE, place(city)).putString(ITEMS, items.toString())
            .putLong(CHECKED, now).putLong(UPDATED, updated).putBoolean(UNSUPPORTED, result == null)
            .putLong(FAILED, result != null && result.partial ? now : 0).commit();
    }

    // Called under Store.class on a selection change, including removal of the final city.
    static void selectionChanged(Context c, Weather.City next) {
        SharedPreferences p = Store.p(c);
        if (next != null && place(next).equals(p.getString(PLACE, ""))) return;
        cancelExcept(c, null);
        SharedPreferences.Editor edit = p.edit().remove(PLACE).remove(ITEMS).remove(CHECKED)
            .remove(UPDATED).remove(FAILED).remove(UNSUPPORTED);
        if (next == null) edit.remove(SEEN);
        edit.apply();
    }

    static void enable(Context c, boolean on) {
        synchronized (Store.class) {
            Store.p(c).edit().putBoolean(ENABLED, on).apply();
            if (on) ensureChannel(c);
            else cancelExcept(c, null);
        }
    }

    private static void cancelExcept(Context c, List<Alert> keep) {
        try {
            JSONArray old = new JSONArray(Store.p(c).getString(ITEMS, "[]"));
            for (int i = 0; i < old.length(); i++) {
                String id = old.getJSONObject(i).getString("id");
                if (keep == null || keep.stream().noneMatch(a -> id.equals(a.id))) {
                    NotificationManager manager = c.getSystemService(NotificationManager.class);
                    if (manager != null) manager.cancel(id, ID);
                }
            }
        } catch (JSONException | RuntimeException ignored) { Log.w("SkyRefresh", "cannot clear warning"); }
    }

    static boolean allowed(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || !nm.areNotificationsEnabled()) return false;
        NotificationChannel channel = nm.getNotificationChannel(CHANNEL);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private static void ensureChannel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "气象预警", NotificationManager.IMPORTANCE_HIGH));
    }

    static int color(Alert a) {
        switch (a.color) {
            case "红": return 0xffc52f36;
            case "橙": return 0xffe86c17;
            case "黄": return 0xffffce40;
            case "蓝": return 0xff2067ba;
            default: return 0xff566474;
        }
    }

    interface Poster { void notify(Alert alert); }

    // Persist only successful deliveries. CAP updates have new IDs, including changes in level.
    static void deliver(SharedPreferences prefs, List<Alert> alerts, Poster poster) {
        List<String> sent = new ArrayList<>();
        try {
            JSONArray history = new JSONArray(prefs.getString(SEEN, "[]"));
            for (int i = 0; i < history.length(); i++) sent.add(history.getString(i));
        } catch (JSONException ignored) { sent.clear(); }
        for (Alert a : alerts) {
            if (sent.contains(a.id)) continue;
            poster.notify(a);
            sent.add(a.id);
            if (sent.size() > 128) sent.remove(0);
            prefs.edit().putString(SEEN, new JSONArray(sent).toString()).commit();
        }
    }

    private static void post(Context c, Weather.City city, State state) {
        try {
            ensureChannel(c);
            if (state.confirmed.isEmpty() || !allowed(c)) return;
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            Intent open = new Intent(c, MainActivity.class).setAction(ACTION);
            PendingIntent tap = PendingIntent.getActivity(c, ID, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            deliver(Store.p(c), state.confirmed, a -> {
                long end = Math.min(a.expires, state.updated + MAX_AGE);
                Notification notice = new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.warning)
                    .setColor(color(a)).setContentTitle(a.headline).setContentText(a.description)
                    .setSubText(city.name + " · 气象预警").setWhen(a.sent).setShowWhen(true)
                    .setStyle(new Notification.BigTextStyle().bigText(a.description))
                    .setTimeoutAfter(Math.max(1L, end - System.currentTimeMillis()))
                    .setContentIntent(tap).setAutoCancel(true).build();
                nm.notify(a.id, ID, notice);
            });
        } catch (RuntimeException denied) { Log.w("SkyRefresh", "warning notification unavailable"); }
    }
}
