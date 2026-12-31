package cn.local.skybook;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Collections;
import java.util.List;

/** All providers use the same snapshot renderer. No network access from the launcher. */
public abstract class SkyWidget extends AppWidgetProvider {
    public static final class Small extends SkyWidget { public Small() { super(2); } }
    public static final class Wide  extends SkyWidget { public Wide()  { super(4); } }
    public static final class Large extends SkyWidget { public Large() { super(8); } }

    private final int cells;
    private SkyWidget(int cells) { this.cells = cells; }

    public static Bitmap preview(Context c, int cells, int mode, int widthPx, int heightPx) {
        return new Snapshot(c, cells, mode).draw(widthPx, heightPx, 2_000_000);
    }

    public static boolean refresh(Context c) {
        boolean ok=true;
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        for (int cells : new int[]{2, 4, 8}) {
            Class<?> type = cells == 2 ? Small.class : cells == 4 ? Wide.class : Large.class;
            int[] ids = manager.getAppWidgetIds(new ComponentName(c, type));
            if (ids.length > 0) ok &= publish(c, manager, cells, ids);
        }
        return ok;
    }

    @Override public void onEnabled(Context c) { Store.schedule(c); }

    @Override public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)
                || Intent.ACTION_DATE_CHANGED.equals(a)) {
            int[] ids = AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, getClass()));
            if (ids.length > 0) {
                Store.checkWidget(c);
                publish(c, AppWidgetManager.getInstance(c), cells, ids);
            }
        } else super.onReceive(c, intent);
    }

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        if (ids != null && ids.length > 0) {
            Store.checkWidget(c);
            publish(c, manager, cells, ids);
        }
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle b) {
        publish(c, manager, cells, new int[]{id});
    }

    private static final class Snapshot {
        final int cells, mode, theme;
        final Weather.City selected;
        final Weather now;
        final List<Weather> cities;

        Snapshot(Context c, int cells, int mode) {
            this.cells = cells;
            this.mode = mode;
            this.theme = Store.theme(c);
            synchronized (Store.class) {
                this.selected = Store.selected(c);
                this.now = Store.read(c, selected);
            }
            this.cities = cells == 4 && mode == 3 ? Store.cached(c) : Collections.<Weather>emptyList();
        }

        Bitmap draw(int w, int h, int pixelLimit) {
            w = Math.max(1, w);
            h = Math.max(1, h);
            double ratio = Math.min(1d, Math.sqrt(pixelLimit / ((double) w * h)));
            ratio = Math.min(ratio, 2048d / Math.max(w, h));
            Bitmap image = Bitmap.createBitmap(Math.max(1, (int)(w * ratio)),
                    Math.max(1, (int)(h * ratio)), Bitmap.Config.ARGB_8888);
            image.setDensity(Bitmap.DENSITY_NONE);
            new SkyPanel(image, theme, cells).paint(now, selected, cities, cells, mode);
            return image;
        }
    }

    // Take the snapshot inside the same lock as the send so an older worker
    // cannot overwrite a more recent widget update.
    private static synchronized boolean publish(Context c, AppWidgetManager manager, int cells, int[] ids) {
        boolean ok=true;
        Snapshot data = new Snapshot(c, cells, Store.mode(c, cells));
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        boolean landscape = c.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        int cap = Math.min(1_500_000, Math.max(1, dm.widthPixels * dm.heightPixels));
        Intent activity = new Intent(c, MainActivity.class).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(c, 81, activity,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        for (int id : ids) {
            Bundle opt = manager.getAppWidgetOptions(id);
            int x = opt.getInt(landscape ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                    : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            int y = opt.getInt(landscape ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                    : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
            if (x <= 0) x = opt.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            if (y <= 0) y = opt.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
            if (x <= 0) x = cells == 2 ? 156 : 328;
            if (y <= 0) y = cells == 8 ? 328 : 156;
            int width = Math.round(x * dm.density), height = Math.round(y * dm.density);
            for (int pass = 0; pass < 3; pass++) {
                RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.sky_widget);
                views.setOnClickPendingIntent(android.R.id.background, open);
                if (pass < 2) {
                    views.setImageViewBitmap(R.id.sky_surface, data.draw(width, height, cap >> (2 * pass)));
                    views.setViewVisibility(R.id.sky_surface, View.VISIBLE);
                    views.setViewVisibility(R.id.sky_intro, View.GONE);
                    views.setContentDescription(R.id.sky_surface, SkyPanel.description(data.now, data.selected));
                } else {
                    views.setViewVisibility(R.id.sky_surface, View.GONE);
                    views.setViewVisibility(R.id.sky_intro, View.VISIBLE);
                    views.setTextViewText(R.id.sky_caption, SkyPanel.description(data.now, data.selected));
                }
                try {
                    manager.updateAppWidget(id, views);
                    if(pass==2)ok=false;
                    break;
                } catch (RuntimeException e) {
                    // Some launchers enforce a lower RemoteViews bitmap budget.
                    if (pass == 2) {ok=false; android.util.Log.w("SkyWidget","Launcher did not accept the widget");}
                }
            }
        }
        return ok;
    }
}
