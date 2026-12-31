package cn.local.skybook;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Opt-in WMO integration check using a fixed public area, without app or location data. */
public final class LiveWarningsTest {
    public static void main(String[] args) throws Exception {
        long now = System.currentTimeMillis();
        List<WarningFeed.Alert> list = WarningFeed.fetch("310000", now);
        Set<String> ids = new HashSet<>();
        DateTimeFormatter time = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)
                .withZone(ZoneId.of("Asia/Shanghai"));
        for (WarningFeed.Alert alert : list) {
            if (alert.expires <= now) throw new AssertionError("返回了已过期的预警");
            if (alert.id == null || alert.id.trim().isEmpty()) throw new AssertionError("预警缺少编号");
            if (!ids.add(alert.id)) throw new AssertionError("返回了重复的预警");
            System.out.println(time.format(Instant.ofEpochMilli(alert.sent)) + "  "
                    + alert.headline.replaceAll("[\\p{Cntrl}\\s]+", " ").trim());
        }
        System.out.println("上海当前有效预警 " + list.size() + " 条");
    }
}
