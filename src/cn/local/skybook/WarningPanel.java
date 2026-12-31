package cn.local.skybook;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import cn.local.skybook.WarningFeed.Alert;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import static cn.local.skybook.Base.*;

/** The banner, bulletin reader and opt-in notification setting share one selected location. */
final class WarningPanel {
    static final int PERMISSION = 45;
    static final String NMC = "https://www.nmc.cn/publish/alarm.html";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)
        .withZone(ZoneId.of("Asia/Shanghai"));
    private final MainActivity a;
    private Weather.City city;
    private Warnings.State state;
    private long checking = -1;
    private boolean manual;
    int back;

    WarningPanel(MainActivity activity) { a = activity; }

    void load(Weather.City selected) {
        city = selected;
        state = Warnings.read(a, city, System.currentTimeMillis());
    }

    boolean changed() {
        Warnings.State now = Warnings.read(a, Store.selected(a), System.currentTimeMillis());
        return state.checked != now.checked || state.failed != now.failed || state.alerts.size() != now.alerts.size();
    }

    void refresh(boolean force) {
        long ticket = Store.revision();
        if (checking == ticket) return;
        if (changed()) a.render(true);
        checking = ticket;
        manual = force;
        if (manual && a.showingWarnings()) a.render(true);
        Context app = a.getApplicationContext();
        Store.IO.execute(() -> {
            Warnings.check(app, ticket, force);
            a.runOnUiThread(() -> {
                if (checking != ticket || a.isDestroyed()) return;
                checking = -1;
                boolean finish = manual && a.showingWarnings();
                manual = false;
                if (finish || changed()) a.render(true);
            });
        });
    }

    private static String time(long stamp) { return TIME.format(Instant.ofEpochMilli(stamp)); }

    private String status() {
        if (city == null) return "请先选择城市";
        if (manual && checking == Store.revision()) return "正在查询…";
        if (state.unsupported) return "未匹配到该地区";
        if (state.failed != 0) return state.failed == state.checked ? "部分预警未更新" : "预警更新失败";
        if (state.checked == 0) return "等待查询";
        if (state.expired(System.currentTimeMillis())) return "等待更新";
        return state.alerts.isEmpty() ? "暂未查到预警" : state.alerts.size() + " 条预警";
    }

    void banner(LinearLayout body) {
        if (state.alerts.isEmpty()) return;
        Alert first = state.alerts.get(0);
        int color = Warnings.color(first);
        LinearLayout row = a.box(H);
        a.touch(row, Look.alpha(color, a.t == 1 ? 60 : 33), 12, () -> { back = 0; a.go(7); });
        a.pad(row, 12, 10, 12, 10);
        ImageView icon = a.add(row, new ImageView(a), 24, 24);
        icon.setImageResource(R.drawable.warning);
        icon.setColorFilter(a.t == 4 || a.t == 1 && first.color.equals("蓝") ? a.ink : color);
        a.gap(row, 10);
        LinearLayout column = a.grow(row, a.box(V));
        a.add(column, a.tx(first.headline, 15, a.ink, true), M, W);
        a.gap(column, 4);
        String more = state.alerts.size() > 1 ? "共 " + state.alerts.size() + " 条" : "查看详情";
        a.add(column, a.tx(time(first.sent) + " 发布  ·  " + (state.failed > 0 ? "上次查询结果" : more),
            12, a.ink, false), M, W);
        a.gap(row, 8);
        a.add(row, a.tx("›", 21, a.ink, false), W, W);
        a.gap(body, 5);
        a.add(body, row, M, W);
    }

    void settings(LinearLayout group) {
        toggle(group);
        a.option(group, "查看气象预警", status(), () -> { back = 3; a.go(7); });
    }

    private void toggle(LinearLayout group) {
        Switch on = new Switch(a);
        on.setText("气象预警通知");
        on.setTextSize(16);
        on.setTextColor(a.ink);
        a.pad(on, 0, 12, 0, 12);
        boolean enabled = Store.p(a).getBoolean(Warnings.ENABLED, false);
        on.setChecked(enabled);
        on.setOnCheckedChangeListener((button, value) -> {
            if (value && Build.VERSION.SDK_INT >= 33 &&
                    a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, PERMISSION);
            } else {
                permissionResult(value);
                if (value && !Warnings.allowed(a)) systemSettings();
            }
        });
        a.add(group, on, M, W);
        String note = "接收所选地区气象台发布的红、橙、黄、蓝等预警。仅覆盖中国大陆可匹配地区。";
        if (enabled && Store.following(a) && !LocationFix.allowed(a, true))
            note += "跟随位置时，需允许后台定位才能在后台查询。";
        paragraph(group, note, 13, a.sub);
        if (!Warnings.allowed(a) && (enabled || Store.p(a).getBoolean("warningDenied", false)))
            a.option(group, "系统通知已关闭", "前往设置", this::systemSettings);
    }

    void permissionResult(boolean yes) {
        Warnings.enable(a, yes);
        a.render(true);
        if (yes) {
            Store.schedule(a);
            a.sync(false);
        }
    }

    void systemSettings() {
        boolean appEnabled = a.getSystemService(NotificationManager.class).areNotificationsEnabled();
        Intent settings = new Intent(appEnabled ? android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
            : android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.getPackageName())
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, Warnings.CHANNEL);
        try { a.startActivity(settings); }
        catch (RuntimeException unavailable) { a.toast("请在系统设置中允许「天气」发送气象预警通知"); }
    }

    void details(LinearLayout body) {
        a.section(body, city == null ? "当前地区" : city.name, status());
        if (state.failed > 0 || state.unsupported || state.checked == 0) {
            String message = city == null ? "请先添加城市，再查看当地气象预警。" :
                state.unsupported ? "无法确定此地点的预警区域。可手动选择中国大陆的城市或区县。" :
                state.failed > 0 ? "部分信息无法核实，请点右上角重试或查看中央气象台。" :
                "正在等待当前位置或预警数据。";
            paragraph(body, message, 14, a.ink);
        }
        for (Alert alert : state.alerts) {
            LinearLayout card = a.group(body);
            a.gap(card, 12);
            LinearLayout head = a.add(card, a.box(H), M, W);
            String tag = alert.color.isEmpty() ? "预警" : alert.color + "色";
            int fg = "黄".equals(alert.color) || "橙".equals(alert.color) ? 0xff281804 : 0xffffffff;
            a.add(head, a.stamp(tag, Warnings.color(alert), fg), W, W);
            a.gap(head, 9);
            a.grow(head, a.tx(alert.headline, 16, a.ink, true));
            a.gap(card, 9);
            boolean cached = state.failed > state.checked || !state.confirmed.contains(alert);
            paragraph(card, (cached ? "缓存  ·  " : "") + alert.sender + "  ·  " + time(alert.sent) + " 发布"
                + (alert.expires == Long.MAX_VALUE ? "" : "\n有效至 " + time(alert.expires)), 12, a.sub);
            paragraph(card, alert.description, 15, a.ink);
            if (!alert.instruction.isEmpty()) {
                a.rule(card);
                a.gap(card, 12);
                a.add(card, a.tx("防御指南", 14, a.ink, true), M, W);
                a.gap(card, 6);
                paragraph(card, alert.instruction, 14, a.ink);
            }
            a.gap(body, 12);
        }
        if (state.checked > 0 && !state.unsupported)
            paragraph(body, "预警列表更新于 " + time(state.updated) + "（北京时间）", 12, a.sub);
        LinearLayout actions = a.group(body);
        toggle(actions);
        a.rule(actions);
        a.option(actions, "中央气象台", "预警信号", () -> {
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(NMC))); }
            catch (RuntimeException unavailable) { a.toast("没有可用的浏览器"); }
        });
        a.gap(body, 12);
        paragraph(body, "中国气象局预警由世界气象组织 SWIC 转发。开启通知后，后台约每 15 分钟检查一次，可能延迟或遗漏。请以当地气象台最新发布为准。", 13, a.sub);
    }

    private void paragraph(LinearLayout group, String text, int size, int fg) {
        TextView line = a.tx(text, size, fg, false);
        line.setLineSpacing(a.dp(4), 1);
        a.pad(line, 0, 0, 0, 12);
        a.add(group, line, M, W);
    }
}
