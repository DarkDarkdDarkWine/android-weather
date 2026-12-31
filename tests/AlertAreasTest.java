package cn.local.skybook;

import java.io.BufferedReader;
import java.io.StringReader;

final class AlertAreasTest {
    static void run() throws Exception {
        AlertAreas areas = new AlertAreas(new BufferedReader(new StringReader(
                "310000\t上海市\t中国\n"
              + "310115\t浦东新区\t上海市\n"
              + "110105\t朝阳区\t北京市\n"
              + "220104\t朝阳区\t吉林省\t长春市\n"
              + "211300\t朝阳市\t辽宁省\n"
              + "211321\t朝阳县\t辽宁省\t朝阳市\n"
              + "320106\t鼓楼区\t江苏省\t南京市\n"
              + "320302\t鼓楼区\t江苏省\t徐州市\n"
              + "440300\t深圳市\t广东省\n"
              + "440304\t福田区\t广东省\t深圳市\n"
              + "652328\t木垒哈萨克自治县\t新疆维吾尔自治区\t昌吉回族自治州\n")));
        expect(areas, "上海", "中国", "310000");
        expect(areas, "上海市", "上海", "310000");
        expect(areas, "浦东新区", "上海市 · 市辖区", "310115");
        expect(areas, "朝阳区", "北京市", "110105");
        expect(areas, "朝阳区", "吉林省 · 长春市", "220104");
        expect(areas, "朝阳", "辽宁省", "211300");
        expect(areas, "朝阳县", "辽宁·朝阳", "211321");
        expect(areas, "深圳市", "广东省", "440300");
        expect(areas, "福田区", "深圳市", "440304");
        expect(areas, "木垒哈萨克自治县", "新疆 · 昌吉回族自治州", "652328");
        expect(areas, "鼓楼区", "江苏省 · 徐州市", "320302");
        expect(areas, "鼓楼区", "江苏省", "");
        expect(areas, "朝阳区", "", "");
        expect(areas, "朝阳区", "辽宁省", "");
        expect(areas, "福田区", "江苏省 · 深圳市", "");
        expect(areas, "福田区附近", "广东省 · 深圳市", "");
        expect(areas, "当前位置", "", "");
    }

    private static void expect(AlertAreas areas, String name, String region, String expected) {
        String actual = areas.find(new Weather.City(name, region, 22.52, 114.06));
        if (!actual.equals(expected))
            throw new AssertionError(name + " " + region + " expected " + expected + ", got " + actual);
    }
}
