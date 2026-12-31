package cn.local.skybook;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Match Chinese administrative names locally. A nearby forecast grid cannot identify a warning area. */
final class AlertAreas {
    private static AlertAreas cached;
    private final Map<String, List<String[]>> byName = new HashMap<>();

    static synchronized String code(Context c, Weather.City city) throws IOException {
        if (cached == null) {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    c.getAssets().open("alert-areas.tsv"), StandardCharsets.UTF_8))) {
                cached = new AlertAreas(in);
            }
        }
        return cached.find(city);
    }

    // Six-digit code, full name, province (or 中国 for municipalities), optional prefecture.
    AlertAreas(BufferedReader in) throws IOException {
        for (String line; (line = in.readLine()) != null; ) {
            String[] row = line.split("\t");
            if (row.length < 3 || row.length > 4 || row[0].length() != 6)
                throw new IOException("行政区划数据格式有误");
            String name = row[1];
            byName.computeIfAbsent(name, key -> new ArrayList<>()).add(row);
            // Offline city names often omit 市. Keep 区 and 县, e.g. 朝阳市 and 朝阳县.
            if (name.endsWith("市"))
                byName.computeIfAbsent(name.substring(0, name.length() - 1), key -> new ArrayList<>()).add(row);
        }
    }

    private static boolean matches(String full, String part) {
        return full.equals(part) || full.replaceFirst("((维吾尔|壮族|回族)?自治区|省|市)$", "").equals(part);
    }

    private static boolean inRegion(String[] row, String[] path) {
        if (path.length == 1) {
            // Geocoder sometimes supplies just the city or just the province.
            return matches(row[2], path[0]) || (row.length == 4 && matches(row[3], path[0]))
                || (row[2].equals("中国") && matches(row[1], path[0]));
        }
        if (path.length != 2 || !matches(row[2], path[0])) return false;
        if (row.length == 4) return matches(row[3], path[1]);
        if (row[2].endsWith("市")) return path[1].equals("市辖区") || matches(row[2], path[1]);
        return matches(row[1], path[1]);
    }

    String find(Weather.City city) {
        if (city == null || city.region.isEmpty()) return "";
        List<String[]> candidates = byName.get(city.name);
        if (candidates == null) return "";
        String[] path = city.region.split("\\s*·\\s*", -1);
        String code = "";
        for (String[] row : candidates) {
            if (!inRegion(row, path)) continue;
            if (!code.isEmpty() && !code.equals(row[0])) return ""; // Ambiguous, e.g. 江苏省 鼓楼区.
            code = row[0];
        }
        return code;
    }
}
