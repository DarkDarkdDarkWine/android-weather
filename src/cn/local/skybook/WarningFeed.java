package cn.local.skybook;

import android.util.JsonReader;
import android.util.JsonToken;
import android.util.LruCache;
import org.json.JSONException;
import org.json.JSONObject;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import javax.xml.parsers.DocumentBuilderFactory;

/** Official CMA CAP messages carried by WMO SWIC. All requests run off the UI thread. */
final class WarningFeed {
    private static final String HOST = "https://severeweather.wmo.int/";
    private static final Pattern PATH = Pattern.compile(
            "cn-cma-xx/[0-9]{4}/(?:[0-9]{2}/){4}[0-9]{2}-[a-f0-9]{1,64}\\.xml");
    private static final Pattern ID = Pattern.compile("[0-9]{6}[A-Z0-9]{8}_[0-9]{14}");
    private static final Pattern STATION = Pattern.compile("^(.{2,40}?气象(?:台|局|中心))");
    private static final Pattern COLOR = Pattern.compile("([红橙黄蓝])色");
    private static final LruCache<String, String> documents = new LruCache<>(16);

    static final class Alert {
        final String id, headline, description, instruction, sender, event, color;
        // CAP may omit expiry. Only the latest in-force index confirms those signals.
        final long sent, expires;

        Alert(JSONObject json) throws JSONException {
            id = json.getString("id");
            headline = json.getString("headline");
            description = json.getString("description");
            instruction = json.getString("instruction");
            sender = json.getString("sender");
            event = json.getString("event");
            color = json.getString("color");
            sent = json.getLong("sent");
            expires = json.getLong("expires");
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("id", id).put("headline", headline)
                    .put("description", description).put("instruction", instruction)
                    .put("sender", sender).put("event", event).put("color", color)
                    .put("sent", sent).put("expires", expires);
        }

        private Alert(String id, long sent, Element root, Element info) throws IOException {
            this.id = id;
            this.sent = sent;
            String end = text(info, "expires");
            expires = end.isEmpty() ? Long.MAX_VALUE : time(end);
            event = text(info, "event");
            headline = text(info, "headline");
            description = text(info, "description");
            instruction = text(info, "instruction");
            // senderName can be a duty officer's personal name.
            Matcher station = STATION.matcher(headline);
            sender = station.find() ? station.group(1) : text(root, "sender").replace('_', ' ');
            if (event.isEmpty() || headline.isEmpty() || description.isEmpty() || sender.isEmpty())
                throw new IOException("预警正文不完整");
            Matcher levels = COLOR.matcher(headline);
            String level = "";
            while (levels.find()) level = levels.group(1);
            color = level;
        }

        int rank() { return color.isEmpty() ? 4 : "红橙黄蓝".indexOf(color); }
    }

    interface Source { String read(String path) throws Exception; }
    private interface Body<T> { T read(Reader reader) throws Exception; }

    static final class Result {
        final long updated;
        final List<Alert> alerts;
        final Set<String> failedIds;
        final boolean partial;
        Result(long updated, List<Alert> alerts, Set<String> failedIds) {
            this.updated = updated;
            this.alerts = alerts;
            this.failedIds = failedIds;
            partial = !failedIds.isEmpty();
        }
    }

    static List<Alert> fetch(String area, long now) throws Exception {
        return fetchResult(area, now).alerts;
    }

    static Result fetchResult(String area, long now) throws Exception {
        long deadline = System.nanoTime() + 15_000_000_000L;
        Map<String, String> loaded = new HashMap<>();
        Source source = path -> {
            String cached = documents.get(path);
            if (cached != null) return cached;
            String xml = request("v2/cap-alerts/" + path, 65536, deadline, cap -> {
                StringBuilder data = new StringBuilder();
                char[] buf = new char[4096];
                for (int n; (n = cap.read(buf)) != -1; ) data.append(buf, 0, n);
                return data.toString();
            });
            loaded.put(path, xml);
            return xml;
        };
        Result result = request("json/wmo_all.json", 8 * 1024 * 1024, deadline,
                in -> parseResult(area, now, in, source));
        // Content-addressed CAP documents are immutable. Always recheck the live index.
        if (!result.partial) loaded.forEach(documents::put);
        return result;
    }

    private static <T> T request(String path, int limit, long deadline, Body<T> body) throws Exception {
        long left = (deadline - System.nanoTime()) / 1_000_000;
        if (left <= 0 || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        HttpsURLConnection c = (HttpsURLConnection) new URL(HOST + path).openConnection();
        c.setConnectTimeout((int)Math.min(4500, left));
        c.setReadTimeout((int)Math.min(6000, left));
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "Skybook/1.0 (Android)");
        try {
            if (c.getResponseCode() != 200) throw new IOException("预警服务暂时不可用");
            try (Reader reader = new FilterReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8)) {
                int total;
                @Override public int read(char[] buf, int off, int len) throws IOException {
                    if (System.nanoTime() >= deadline || Thread.currentThread().isInterrupted())
                        throw new InterruptedIOException();
                    int n = super.read(buf, off, len);
                    if (n > 0 && (total += n) > limit) throw new IOException("预警数据过大");
                    return n;
                }
            }) {
                return body.read(reader);
            }
        } finally { c.disconnect(); }
    }

    // SWIC's global index is a snapshot. The shorter RSS feed also contains cancellations
    // and can drop still-active signals during busy periods. Keep only local links in memory.
    private static long links(String area, long now, Reader index, Map<String, String> links,
            Set<String> failed) throws IOException {
        if (!area.matches("[0-9]{6}")) throw new IllegalArgumentException("预警地区无效");
        JsonReader r = new JsonReader(index);
        int expected = -1, count = 0;
        long updated = 0;
        boolean hasCma = false;
        r.beginObject();
        while (r.hasNext()) {
            switch (r.nextName()) {
                case "itemCount": expected = r.nextInt(); break;
                case "lastUpdated": updated = time(r.nextString().replace(' ', 'T') + "Z"); break;
                case "items":
                    r.beginArray();
                    while (r.hasNext()) {
                        count++;
                        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue; }
                        String id = "", path = "";
                        r.beginObject();
                        while (r.hasNext()) {
                            String field = r.nextName();
                            if ("id".equals(field) && r.peek() == JsonToken.STRING) id = r.nextString();
                            else if (("url".equals(field) || "capURL".equals(field))
                                    && r.peek() == JsonToken.STRING) path = r.nextString();
                            else r.skipValue();
                        }
                        r.endObject();
                        boolean domestic = path.startsWith("cn-cma-xx/");
                        boolean validId = ID.matcher(id).matches();
                        if (domestic && validId) hasCma = true;
                        if (!domestic && !validId) continue;
                        if (id.length() < 6 || !covers(id.substring(0, 6), area)) continue;
                        if (!validId || !PATH.matcher(path).matches()) failed.add(id);
                        else links.put(id, path);
                        if (links.size() + failed.size() > 12) throw new IOException("预警条数异常");
                    }
                    r.endArray();
                    break;
                default: r.skipValue();
            }
        }
        r.endObject();
        // A missing national feed can mean an outage. Don't clear the cache in that case.
        if (r.peek() != JsonToken.END_DOCUMENT || !hasCma || count != expected
                || updated < now - 90 * 60000L || updated > now + 5 * 60000L)
            throw new IOException("预警列表不完整或已过期");
        return updated;
    }

    private static boolean covers(String code, String area) {
        return area.startsWith(code.substring(0, code.endsWith("0000") ? 2 : code.endsWith("00") ? 4 : 6));
    }

    private static boolean applies(Element info, String area) throws IOException {
        NodeList codes = info.getElementsByTagName("geocode");
        boolean known = false;
        for (int i = 0; i < codes.getLength(); i++) {
            Element item = (Element)codes.item(i);
            if (!text(item, "valueName").equals("CPEAS Geographic Code")) continue;
            String value = text(item, "value");
            if (!value.matches("[0-9]{12}")) continue;
            known = true;
            String code = value.substring(0, 6);
            if (covers(code, area) || covers(area, code)) return true;
        }
        if (!known) throw new IOException("预警影响地区不明");
        return false;
    }

    private static long time(String raw) { return OffsetDateTime.parse(raw).toInstant().toEpochMilli(); }

    private static String text(Element parent, String tag) {
        NodeList children = parent.getElementsByTagName(tag);
        return children.getLength() == 0 ? "" : children.item(0).getTextContent().trim();
    }

    private static String required(Element parent, String tag) throws IOException {
        String value = text(parent, tag);
        if (value.isEmpty()) throw new IOException("预警字段缺失 " + tag);
        return value;
    }

    static List<Alert> parse(String area, long now, Reader index, Source source) throws Exception {
        return parseResult(area, now, index, source).alerts;
    }

    static Result parseResult(String area, long now, Reader index, Source source) throws Exception {
        Map<String, String> paths = new LinkedHashMap<>();
        Set<String> failed = new HashSet<>();
        long updated = links(area, now, index, paths, failed);
        Map<String, Alert> latest = new HashMap<>();
        Set<String> removed = new HashSet<>();
        int read = 0;
        Exception lastFailure = null;
        for (Map.Entry<String, String> link : paths.entrySet()) {
            String id = link.getKey();
            try {
                readAlert(area, now, id, source.read(link.getValue()), latest, removed);
                failed.remove(id);
                read++;
            } catch (Exception failure) {
                if (failure instanceof InterruptedException || Thread.currentThread().isInterrupted())
                    throw failure;
                lastFailure = failure;
                failed.add(id);
            }
        }
        if (read == 0 && !failed.isEmpty()) throw new IOException("无法读取当地预警", lastFailure);
        // Never carry over a cached document explicitly cancelled or replaced by a readable CAP.
        failed.removeAll(removed);
        List<Alert> result = new ArrayList<>();
        for (Alert alert : latest.values()) if (!removed.contains(alert.id)) result.add(alert);
        result.sort(Comparator.comparingInt(Alert::rank).thenComparingLong(a -> -a.sent));
        return new Result(updated, result, failed);
    }

    private static void readAlert(String area, long now, String id, String xml,
            Map<String, Alert> latest, Set<String> removed) throws Exception {
        if (xml.contains("<!DOCTYPE")) throw new IOException("预警格式异常");
        Element root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new InputSource(new StringReader(xml))).getDocumentElement();
        if (!"alert".equals(root.getTagName()) || !id.equals(text(root, "identifier")))
            throw new IOException("预警编号不符");
        if (!"Actual".equals(required(root, "status")) || !"Public".equals(required(root, "scope"))) return;
        String type = required(root, "msgType");
        long sent = time(required(root, "sent"));
        if (sent > now) return;
        if ("Cancel".equals(type) || "Update".equals(type)) {
            Matcher refs = ID.matcher(text(root, "references"));
            while (refs.find()) removed.add(refs.group());
        }
        if (!"Alert".equals(type) && !"Update".equals(type)) return;
        NodeList infos = root.getElementsByTagName("info");
        Element info = null;
        for (int i = 0; i < infos.getLength(); i++) {
            Element item = (Element)infos.item(i);
            if ("zh-CN".equalsIgnoreCase(text(item, "language"))) { info = item; break; }
        }
        if (info == null) throw new IOException("缺少中文预警正文");
        if (!"Met".equals(required(info, "category"))) return;
        String effective = text(info, "effective");
        if (!effective.isEmpty() && time(effective) > now) return;
        Alert alert = new Alert(id, sent, root, info);
        // Keep withdrawals and changes of area from reviving an older signal.
        if (alert.expires <= now || alert.headline.contains("解除") || alert.headline.contains("取消")
                || !applies(info, area)) removed.add(id);
        String key = alert.sender + "/" + alert.event;
        Alert old = latest.get(key);
        if (old == null || old.sent < alert.sent || (old.sent == alert.sent && removed.contains(old.id)))
            latest.put(key, alert);
    }
}
