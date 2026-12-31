package cn.local.skybook;

import android.content.Context;
import cn.local.skybook.WarningFeed.Alert;
import cn.local.skybook.WarningFeed.Result;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;

final class WarningsTest {
    private static final long NOW = 1800000000000L;

    private static Alert example(String id, String event, String color, long end) throws Exception {
        return new Alert(new JSONObject().put("id", id).put("sender", "测试气象台")
                .put("headline", event + color + "色预警").put("description", "测试内容")
                .put("instruction", "").put("event", event).put("color", color)
                .put("sent", NOW - Store.MIN).put("expires", end));
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void run(Context c) throws Exception {
        Weather.City city = new Weather.City("朝阳区", "北京市", 39.92, 116.44);
        Weather.City other = new Weather.City("朝阳区", "吉林省 · 长春市", 43.83, 125.29);
        Store.choose(c, city);
        long ticket = Store.revision();
        check(!Store.p(c).getBoolean(Warnings.ENABLED, false), "默认未订阅通知");
        Store.p(c).edit().putBoolean("digest", true).apply();
        Warnings.enable(c, true);
        Alert rain = example("rain", "暴雨", "蓝", NOW + Store.MIN);
        Alert wind = example("wind", "大风", "黄", Long.MAX_VALUE);
        Alert upgrade = example("rain2", "暴雨", "红", NOW + 2 * Store.MIN);
        List<Alert> first = Arrays.asList(wind, rain);
        Warnings.save(c, city, new Result(NOW, first, Collections.emptySet()), NOW);
        check(Warnings.read(c, city, NOW).alerts.size() == 2, "缓存多条预警");
        check(Warnings.read(c, city, NOW + Store.MIN).alerts.size() == 1, "到期撤下");
        check(Warnings.read(c, city, NOW + 60 * Store.MIN).alerts.isEmpty(), "无截止时间不可永久有效");
        check(Warnings.read(c, city, NOW - 1).alerts.isEmpty(), "未来缓存");
        check(Warnings.read(c, other, NOW).alerts.isEmpty(), "重名城市不共用预警");
        List<String> posted = new ArrayList<>();
        Warnings.deliver(Store.p(c), first, a -> posted.add(a.id));
        Warnings.deliver(Store.p(c), first, a -> posted.add(a.id));
        check(posted.equals(Arrays.asList("wind", "rain")), "刷新不重复发送");
        try {
            Warnings.deliver(Store.p(c), Arrays.asList(upgrade), a -> { throw new SecurityException(); });
            throw new AssertionError("未尝试发送升级预警");
        } catch (SecurityException expected) {}
        long next = NOW + Store.MIN;
        Warnings.save(c, city, new Result(next, Arrays.asList(upgrade), Collections.singleton(wind.id)), next);
        Warnings.State state = Warnings.read(c, city, next);
        check(state.failed == next && state.alerts.size() == 2 && state.confirmed.size() == 1,
                "单条失败时保留尚在列表的旧预警，只推送已核实的条目");
        Warnings.deliver(Store.p(c), state.confirmed, a -> posted.add(a.id));
        check(posted.equals(Arrays.asList("wind", "rain", "rain2")), "通知失败允许重试，升级重新发送");
        check(Warnings.read(c, city, NOW + 60 * Store.MIN).alerts.isEmpty(), "部分刷新不能延长缓存寿命");
        Warnings.save(c, city, new Result(next, Collections.emptyList(), Collections.emptySet()), next);
        check(Warnings.read(c, city, next).alerts.isEmpty(), "撤销后的列表");
        try {
            Warnings.save(c, city, new Result(NOW, first, Collections.emptySet()), next);
            throw new AssertionError("旧快照恢复已撤销的预警");
        } catch (IOException expected) {}
        Store.choose(c, other);
        Warnings.check(c, ticket, true);
        check(Warnings.read(c, other, next).checked == 0, "过时任务不查询新城市");
        Warnings.save(c, other, null, next);
        check(Warnings.read(c, other, next).unsupported, "不支持的地区不可显示为无预警");
        Warnings.enable(c, false);
        check(Store.p(c).getBoolean("digest", false), "开关不影响早晚预报");
        System.out.println("PASS WarningsTest");
    }
}
