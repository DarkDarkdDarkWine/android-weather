package cn.local.skybook;

import java.io.IOException;
import java.io.StringReader;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.List;
import org.json.JSONObject;

/** Offline SWIC snapshot and bilingual CAP fixtures. No network, application or location access. */
final class WarningFeedTest {
    private static final long NOW = Instant.parse("2026-08-10T02:00:00Z").toEpochMilli();
    private static final String CITY = "31000041600000_20260810090000";
    private static final String UPDATE = "31000041600000_20260810093000";
    private static final String LOCAL = "310115Y0100000_20260810090001";
    private static final String OTHER = "31010141600000_20260810090002";
    private static final String DIR = "cn-cma-xx/2026/08/10/01/00/00-";
    private static final String END = "<expires>2026-08-10T11:00:00+08:00</expires>";

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static String index(String... ids) {
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < ids.length; i++) {
            if (i > 0) rows.append(',');
            rows.append("{\"id\":\"").append(ids[i]).append("\",\"url\":\"")
                .append(DIR).append(i).append(".xml\"}");
        }
        return "{\"lastUpdated\":\"2026-08-10 01:59:00\",\"itemCount\":"
                + ids.length + ",\"items\":[" + rows + "]}";
    }

    private static String xml(String id, String area, String level) {
        String sent = id.equals(UPDATE) ? "09:30:00" : "09:00:00";
        return "<alert xmlns=\"urn:oasis:names:tc:emergency:cap:1.2\"><identifier>" + id + "</identifier>"
                + "<sender>Shanghai_Observatory</sender><sent>2026-08-10T" + sent + "+08:00</sent>"
                + "<status>Actual</status><scope>Public</scope><msgType>Alert</msgType>"
                + "<info><language>en-US</language><headline>Rain</headline></info>"
                + "<info><language>zh-CN</language><category>Met</category><event>暴雨</event>"
                + "<severity>Extreme</severity><effective>2026-08-10T09:00:00+08:00</effective>" + END
                + "<senderName>签发员</senderName><headline>上海市气象台发布暴雨" + level + "预警</headline>"
                + "<description>预警正文</description><instruction>防御指南</instruction><area><geocode>"
                + "<valueName>CPEAS Geographic Code</valueName><value>" + area + "000000</value>"
                + "</geocode></area></info></alert>";
    }

    private static List<WarningFeed.Alert> read(String index, String... docs) throws Exception {
        return snapshot(index, docs).alerts;
    }

    private static WarningFeed.Result snapshot(String index, String... docs) throws Exception {
        return WarningFeed.parseResult("310115", NOW, new StringReader(index), path -> {
            int i = Integer.parseInt(path.substring(DIR.length(), path.length() - 4));
            if (i >= docs.length) throw new AssertionError("不应下载无关地区的预警");
            if (docs[i] == null) throw new SocketTimeoutException("timeout");
            return docs[i];
        });
    }

    private static void reject(String index, String xml) throws Exception {
        try { read(index, xml); }
        catch (IOException expected) { return; }
        throw new AssertionError("异常数据被当成了有效预警列表");
    }

    static void run() throws Exception {
        String city = xml(CITY, "310000", "黄色");
        String local = xml(LOCAL, "310115", "橙色").replace("上海市气象台", "浦东新区气象台");
        List<WarningFeed.Alert> alerts = read(index(CITY, LOCAL, OTHER).replace("url", "capURL"), city, local);
        check(alerts.size() == 2 && alerts.get(0).color.equals("橙"), "本区与全市预警应按颜色排序");
        WarningFeed.Alert alert = new WarningFeed.Alert(new JSONObject(alerts.get(1).json().toString()));
        check(alert.id.equals(CITY) && alert.sender.equals("上海市气象台") && alert.event.equals("暴雨")
                && alert.color.equals("黄") && alert.description.equals("预警正文") && alert.instruction.equals("防御指南")
                && alert.sent == NOW - 3600000 && alert.expires == NOW + 3600000, "中文原文、发布台与时间缓存");
        check(read(index(OTHER)).isEmpty(), "兄弟区预警");
        check(WarningFeed.parse("310000", NOW, new StringReader(index(LOCAL)), path -> {
            throw new AssertionError("市级订阅不应拉取子区预警");
        }).isEmpty(), "子区预警");
        check(read(index(CITY), xml(CITY, "310101", "红色")).isEmpty(), "上级台发布但仅涉及其他区县");
        check(read(index(CITY), city.replace("黄色", "")).get(0).color.isEmpty(), "不能从 severity 猜颜色");
        check(read(index(CITY), city.replace("黄色", "蓝色")).get(0).color.equals("蓝"), "蓝色预警");
        check(read(index(CITY), city.replace(END, "")).get(0).expires == Long.MAX_VALUE, "未指定截止时间");
        check(read(index(CITY), city.replace("11:00", "10:00")).isEmpty(), "到期即失效");
        check(read(index(CITY), city.replace("09:00", "10:01")).isEmpty(), "未来发布");
        check(read(index(CITY), city.replace("Actual", "Exercise")).isEmpty(), "演练");
        check(read(index(CITY), city.replace("Public", "Private")).isEmpty(), "非公开预警");
        check(read(index(CITY), city.replace("发布", "解除")).isEmpty(), "解除");

        String update = xml(UPDATE, "310000", "红色");
        alerts = read(index(UPDATE, CITY), update, city);
        check(alerts.size() == 1 && alerts.get(0).color.equals("红"), "同台同类仅保留最新一条");
        String replaced = update.replace("<msgType>Alert", "<references>station," + CITY
                + ",2026-08-10T09:00:00+08:00</references><msgType>Update").replace("暴雨", "大风");
        alerts = read(index(CITY, UPDATE), city, replaced);
        check(alerts.size() == 1 && alerts.get(0).id.equals(UPDATE), "更新取代旧编号");
        check(read(index(CITY, UPDATE), city, replaced.replace("Update", "Cancel")).isEmpty(), "撤销");

        WarningFeed.Result result = snapshot(index(CITY, LOCAL, "320101BadId"), null, local);
        check(result.partial && result.failedIds.size() == 1 && result.failedIds.contains(CITY)
                && result.updated == NOW - 60000 && result.alerts.size() == 1
                && result.alerts.get(0).id.equals(LOCAL), "单条超时应保留其余有效预警及索引时间");
        result = snapshot(index(CITY, "320101BadId"), city);
        check(!result.partial && result.alerts.size() == 1, "不受其他地区异常编号影响");
        result = snapshot(index(CITY, LOCAL), city, local.replace("zh-CN", "es"));
        check(result.partial && result.failedIds.contains(LOCAL) && result.alerts.size() == 1,
                "单条缺少中文原文");
        result = snapshot(index(CITY, UPDATE), null, replaced);
        check(result.failedIds.isEmpty() && result.alerts.size() == 1 && result.alerts.get(0).id.equals(UPDATE),
                "已被取代的旧预警即使下载失败也不能恢复");
        result = snapshot(index(UPDATE, CITY), replaced.replace("Update", "Cancel"), null);
        check(result.failedIds.isEmpty() && result.alerts.isEmpty(), "撤销的旧预警即使下载失败也不能恢复");

        reject(index(CITY).replace("01:59:00", "00:01:00"), city);
        reject(index(CITY).replace("01:59:00", "03:01:00"), city);
        reject(index(CITY).replace("itemCount\":1", "itemCount\":2"), city);
        reject(index(CITY).replace(DIR, "cn-cma-xx/../"), city);
        reject(index(CITY).replace(DIR, "https://example.org/"), city);
        reject(index(CITY), local);
        reject(index(CITY), city.replace("zh-CN", "es"));
        reject(index(CITY), city.replace("Actual", ""));
        reject(index(CITY), "<!DOCTYPE alert>" + city);
        reject(index(CITY), null);
        System.out.println("PASS WarningFeedTest");
    }
}
