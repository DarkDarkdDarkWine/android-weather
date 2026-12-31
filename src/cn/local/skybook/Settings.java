package cn.local.skybook;

import android.app.Dialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import static cn.local.skybook.Base.*;
import static cn.local.skybook.Look.*;

/** Theme swatches and live previews rendered with the launcher's own painter. */
final class Settings {
    final MainActivity a;
    private int cells = 4;
    private static final int[] CELLS = {2, 4, 8};
    private static final String[] SIZES = {"2 × 2", "4 × 2", "4 × 4"};
    private static final String[][] LAYOUTS = {
        {"当前天气", "未来三天", "空气质量", "生活指数"},
        {"今日与未来", "逐日预报", "逐时预报", "多城天气"},
        {"七天气温趋势"}
    };

    Settings(MainActivity a) { this.a = a; }

    private int index() { return cells == 2 ? 0 : cells == 4 ? 1 : 2; }

    // A single selection target, even when TalkBack is enabled.
    private void selectable(LinearLayout row, int style, int fill, boolean on,
                            String label, Runnable accept) {
        int radius = a.dp(style == 3 ? 3 : 18);
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(fill);
        outline.setCornerRadius(radius);
        outline.setStroke(Math.max(1, a.dp(on ? 2 : .8f)),
                on ? accent(style) : alpha(a.ink, 35));
        row.setBackground(new RippleDrawable(
                ColorStateList.valueOf(alpha(accent(style), 42)), outline, null));
        row.setClipToOutline(true);
        row.setSelected(on);
        row.setContentDescription(label);
        row.setFocusable(true);
        row.setOnClickListener(v -> accept.run());
    }

    private View check(int style, boolean on) {
        return new View(a) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float u = Math.min(getWidth(), getHeight()) / 22f;
                c.scale(u, u);
                p.setStyle(on ? Paint.Style.FILL : Paint.Style.STROKE);
                p.setStrokeWidth(1.3f);
                p.setColor(on ? accent(style) : alpha(ink(style), 76));
                c.drawCircle(11, 11, 9, p);
                if (on) {
                    p.setColor(style == 1 || style == 4 ? 0xff292b32 : 0xffffffff);
                    p.setStrokeWidth(2f);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    c.drawLine(6.8f, 11, 9.7f, 14, p);
                    c.drawLine(9.7f, 14, 15.5f, 8, p);
                }
            }
        };
    }

    private void caption(LinearLayout card, int style, String title, boolean chosen) {
        LinearLayout foot = a.box(H);
        a.pad(foot, 10, 6, 8, 6);
        TextView label = a.single(a.tx(title, 14, ink(style), chosen));
        label.setTypeface(Typeface.create(style == 2 ? "serif" : style == 3 ? "monospace"
                : "sans-serif-medium", chosen ? Typeface.BOLD : Typeface.NORMAL));
        a.grow(foot, label);
        a.add(foot, check(style, chosen), 22, 22);
        a.add(card, foot, M, W);
    }

    private static final String[] TOWN = {"杭州","厦门","苏州","北京","青岛","上海","大理","成都"};
    private static final String[] TEMP = {"26°","24°","19°","23°","25°","22°","21°","24°"};
    private static final int[] CODE = {0, 2, 61, 0, 0, 2, 0, 2};

    private final class Sample extends View {
        final int style;
        final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        final Typeface regular;
        Sample(int style) {
            super(a);
            this.style = style;
            regular = Typeface.create(style == 2 ? "serif" : style == 3 ? "monospace" :
                    "sans-serif", Typeface.NORMAL);
        }
        @Override protected void onDraw(Canvas c) {
            float f = Math.min(getWidth() / 166f, getHeight() / 106f);
            if (f <= 0) return;
            c.translate((getWidth() - 166*f) * .5f, (getHeight() - 106*f) * .5f);
            c.scale(f, f);
            pen.setTypeface(regular);
            pen.setColor(ink(style));
            pen.setTextSize(13);
            c.drawText(TOWN[style], 13, 24, pen);
            pen.setTextSize(30);
            c.drawText(TEMP[style], 12, 58, pen);
            pen.setColor(alpha(ink(style), 35));
            c.drawRect(42, 78, 43, 89, pen);
            int saved = c.save();
            c.scale(1 / f, 1 / f);
            Art.draw(c, style, CODE[style], false, 113*f, 52*f, 95*f);
            Art.draw(c, style, CODE[style] == 0 ? 2 : 0, false, 25*f, 83*f, 25*f);
            Art.draw(c, style, CODE[style] == 61 ? 71 : 61, false, 60*f, 83*f, 25*f);
            c.restoreToCount(saved);
        }
    }

    void themes(LinearLayout body) {
        LinearLayout hint = a.box(H);
        a.pad(hint, 1, 6, 1, 13);
        a.grow(hint, a.single(a.tx("当前主题  " + NAMES[a.t], 14, a.ink, true)));
        a.add(hint, a.tx("示例天气", 12, a.sub, false), W, W);
        a.add(body, hint, M, W);
        int height = Math.max(80, Math.min(146, Math.round((a.wide - 54) * .318f)));
        for (int i = 0; i < NAMES.length; i += 2) {
            LinearLayout row = a.box(H);
            for (int j = 0; j < 2; ++j) {
                int style = i + j;
                boolean chosen = style == a.t;
                if (j > 0) a.gap(row, 12);
                LinearLayout card = a.box(V);
                selectable(card, style, bg(style), chosen, NAMES[style] + "主题", () -> {
                    if (Store.theme(a) != style) {
                        Store.p(a).edit().putInt("theme", style).apply();
                        apply();
                    }
                });
                a.pad(card, 4, 4, 4, 4);
                a.add(card, new Sample(style), M, height);
                View divider = new View(a);
                divider.setBackgroundColor(alpha(ink(style), 24));
                card.addView(divider, new LinearLayout.LayoutParams(M, Math.max(1, a.dp(.55f))));
                caption(card, style, NAMES[style], chosen);
                a.grow(row, card);
            }
            a.add(body, row, M, W);
            a.gap(body, 12);
        }
        a.gap(body, 3);
        a.add(body, a.button("回到今日", true, () -> a.go(0)), M, W);
        a.gap(body, 18);
    }

    private void apply() {
        try { SkyWidget.refresh(a); }
        catch (RuntimeException launcher) { a.toast("设置已保存，桌面小部件稍后更新"); }
        a.render(true);
    }

    void widgets(LinearLayout body) {
        final int pos = index();
        final int size = cells;
        final String[] names = LAYOUTS[pos];
        final int chosen = Math.max(0, Math.min(names.length - 1, Store.mode(a, size)));
        a.gap(body, 6);
        a.segments(body, SIZES, pos, i -> {
            if (size != CELLS[i]) {
                cells = CELLS[i];
                a.render(true);
            }
        });
        a.gap(body, 14);
        a.add(body, a.button("添加到桌面   ·   " + names[chosen], true, () -> pin(size)), M, W);
        LinearLayout info = a.box(H);
        a.pad(info, 2, 0, 0, 2);
        a.grow(info, a.single(a.tx(NAMES[a.t] + "主题  ·  " + SIZES[pos], 13, a.sub, false)));
        TextView help = a.mini("手动添加  ›", 13, "小米桌面手动添加方法", this::instructions);
        a.pad(help, 9, 0, 4, 0);
        a.add(info, help, W, 44);
        a.add(body, info, M, W);

        if (Store.current(a) == null) {
            TextView wait = a.button("选择城市并更新天气", false, () -> a.go(0));
            a.add(body, wait, M, W);
            a.gap(body, 12);
        }
        int columns = size == 2 ? 2 : 1;
        int widthDp = Math.max(90, (a.wide - 32 - (columns - 1) * 12) / columns - 16);
        int width = Math.min(1120, a.dp(widthDp));
        int height = size == 4 ? Math.round(width * (156f / 332f)) : width;
        for (int i = 0; i < names.length; i += columns) {
            LinearLayout row = a.box(H);
            for (int j = 0; j < columns; j++) {
                final int mode = i + j;
                if (j > 0) a.gap(row, 12);
                LinearLayout card = a.box(V);
                selectable(card, a.t, a.panel, chosen == mode,
                        SIZES[pos] + "，" + names[mode], () -> {
                    if (Store.mode(a, size) != mode) {
                        Store.p(a).edit().putInt("layout" + size, mode).apply();
                        apply();
                    }
                });
                a.pad(card, 7, 7, 7, 3);
                ImageView preview = new ImageView(a);
                preview.setAdjustViewBounds(true);
                preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
                preview.setImageBitmap(SkyWidget.preview(a, size, mode, width, height));
                a.add(card, preview, M, W);
                caption(card, a.t, names[mode], chosen == mode);
                a.grow(row, card);
            }
            a.add(body, row, M, W);
            a.gap(body, 12);
        }
        if (names.length > 1) {
            a.add(body, a.center("轻点预览即可切换桌面上同尺寸的小部件", 12, a.sub, false), M, W);
        }
        a.gap(body, 18);
    }

    private void pin(int size) {
        Class<?> provider = size == 2 ? SkyWidget.Small.class :
                size == 4 ? SkyWidget.Wide.class : SkyWidget.Large.class;
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(a);
            if (manager != null && manager.isRequestPinAppWidgetSupported()
                    && manager.requestPinAppWidget(new ComponentName(a, provider), null, null)) return;
        } catch (RuntimeException unavailable) {
            // Vendor launchers can reject pin requests even if they advertise support.
        }
        instructions();
    }

    private void instructions() {
        LinearLayout content = a.box(V);
        String[] steps = {"长按桌面空白处，选择「小部件」", "轻点「全部应用」",
                "滑到最下方，打开「安卓小部件」", "找到「天气」，选择 " + SIZES[index()] + " 添加"};
        for (int i = 0; i < steps.length; ++i) {
            LinearLayout row = a.box(H);
            a.pad(row, 0, 8, 0, 8);
            TextView num = a.center(String.valueOf(i + 1), 13, a.ac, true);
            num.setBackground(a.round(a.soft, 14));
            a.add(row, num, 28, 28);
            a.gap(row, 12);
            a.grow(row, a.tx(steps[i], 15, a.ink, false));
            a.add(content, row, M, W);
        }
        a.gap(content, 14);
        TextView done = a.button("知道了", true, () -> {});
        a.add(content, done, M, W);
        Dialog dialog = a.sheet("在小米桌面添加", content);
        done.setOnClickListener(v -> dialog.dismiss());
    }
}

