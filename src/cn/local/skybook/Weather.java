package cn.local.skybook;

import android.content.Context;
import android.content.res.AssetManager;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

/** Open-Meteo forecasts, CAMS air quality and GeoNames lookup. Network methods run off the UI thread. */
public final class Weather {
    private static volatile AssetManager assets;

    public static void init(Context context) {
        assets = context.getApplicationContext().getAssets();
    }

    public static final class City {
        public String name, region;
        public double lat, lon;

        public City(String name, String region, double lat, double lon) {
            if (name == null || name.trim().isEmpty() || !(Math.abs(lat) <= 90 && Math.abs(lon) <= 180))
                throw new IllegalArgumentException("地点信息无效");
            this.name = name.trim();
            this.region = region == null ? "" : region.trim();
            this.lat = lat;
            this.lon = lon;
        }

        private JSONObject object() throws JSONException {
            return new JSONObject().put("name", name).put("region", region).put("lat", lat).put("lon", lon);
        }

        public String json() {
            try { return object().toString(); }
            catch (JSONException e) { throw new IllegalArgumentException("地点信息无效", e); }
        }

        public static City parse(String s) {
            try {
                JSONObject obj = new JSONObject(s);
                return new City(obj.getString("name"), obj.optString("region", ""),
                        obj.getDouble("lat"), obj.getDouble("lon"));
            } catch (JSONException e) { throw new IllegalArgumentException("地点信息无效", e); }
        }
    }

    public static final class Hour {
        public long time;
        public int temp, code, rain, wind;
        public boolean night;
    }

    public static final class Day {
        public long time, sunrise, sunset;
        public int low, high, code, rain, uv, wind;
    }

    public City city;
    public long stamp;
    public String zone;
    public int temp, feels, code, humidity, wind, direction, uv, pressure, visibility;
    /** US AQI (CAMS); particulate concentrations in µg/m³. -1 denotes missing data. */
    public int aqi = -1, pm25 = -1, pm10 = -1;
    public boolean night;
    public final List<Hour> hours = new ArrayList<>();
    public final List<Day> days = new ArrayList<>();

    private static final String FORECAST = "https://api.open-meteo.com/v1/forecast?";
    private static final String AIR = "https://air-quality-api.open-meteo.com/v1/air-quality?";
    private static final String GEO = "https://geocoding-api.open-meteo.com/v1/search?language=zh&count=30&name=";
    private static final String FIELDS =
            "&timezone=auto&timeformat=unixtime&forecast_days=15&wind_speed_unit=kmh"
            + "&current=temperature_2m,apparent_temperature,weather_code,relative_humidity_2m,"
            + "wind_speed_10m,wind_direction_10m,is_day,uv_index,pressure_msl,visibility"
            + "&hourly=temperature_2m,weather_code,precipitation_probability,wind_speed_10m,is_day"
            + "&daily=temperature_2m_max,temperature_2m_min,weather_code,precipitation_probability_max,"
            + "uv_index_max,wind_speed_10m_max,sunrise,sunset";

    private final JSONObject forecast;
    private final JSONObject air;

    public static Weather fetch(City c) throws Exception {
        final String coords = String.format(Locale.ROOT, "latitude=%.2f&longitude=%.2f", c.lat, c.lon);
        FutureTask<JSONObject> airRequest = new FutureTask<>(() ->
                request(AIR + coords + "&current=us_aqi,pm2_5,pm10&timeformat=unixtime", 6500)
                        .optJSONObject("current"));
        Thread worker = new Thread(airRequest, "skybook-air");
        worker.setDaemon(true);
        worker.start();
        try {
            JSONObject forecast = request(FORECAST + coords + FIELDS, 8000);
            JSONObject air = null;
            try {
                air = airRequest.get(4700, TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException ignored) {
                // Air quality is optional. Never replace a failed request with an invented index.
            }
            return new Weather(c, System.currentTimeMillis(), forecast, air);
        } finally {
            airRequest.cancel(true);
        }
    }

    private static JSONObject request(String endpoint, int timeout) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(endpoint).openConnection();
        connection.setConnectTimeout(Math.min(timeout, 5500));
        connection.setReadTimeout(timeout);
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "Skybook/1.0 (Android)");
        try {
            int status = connection.getResponseCode();
            if (status == 429) throw new IOException("请求过于频繁，请稍后再试");
            if (status != 200) throw new IOException("天气服务暂时不可用（" + status + "）");
            try (InputStream in = new BufferedInputStream(connection.getInputStream());
                 ByteArrayOutputStream data = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    if (data.size() + count > 524288) throw new IOException("天气服务返回数据过大");
                    data.write(buffer, 0, count);
                }
                JSONObject result = new JSONObject(new String(data.toByteArray(), StandardCharsets.UTF_8));
                if (result.optBoolean("error")) throw new IOException("天气服务暂时不可用");
                return result;
            }
        } finally {
            connection.disconnect();
        }
    }

    private static int number(Object raw) {
        if (!(raw instanceof Number)) return -1;
        double value = ((Number) raw).doubleValue();
        return Double.isFinite(value) ? (int) Math.round(value) : -1;
    }

    private static int item(JSONObject series, String key, int i) {
        JSONArray values = series.optJSONArray(key);
        return values == null ? -1 : number(values.opt(i));
    }

    private static long sun(JSONObject series, String key, int i) {
        JSONArray values = series.optJSONArray(key);
        long seconds = values == null ? -1 : values.optLong(i, -1);
        return seconds > 0 ? seconds * 1000L : -1;
    }

    private Weather(City city, long stamp, JSONObject forecast, JSONObject air) throws Exception {
        this.city = city;
        this.stamp = stamp;
        this.forecast = forecast;
        this.air = air;
        zone = forecast.getString("timezone");
        ZoneId cityZone = ZoneId.of(zone);
        int offset = forecast.getInt("utc_offset_seconds");
        JSONObject current = forecast.getJSONObject("current");
        temp = (int) Math.round(current.getDouble("temperature_2m"));
        code = current.getInt("weather_code");
        night = current.getInt("is_day") == 0;
        feels = number(current.opt("apparent_temperature"));
        humidity = number(current.opt("relative_humidity_2m"));
        wind = number(current.opt("wind_speed_10m"));
        direction = number(current.opt("wind_direction_10m"));
        if (direction == 360) direction = 0;
        uv = number(current.opt("uv_index"));
        pressure = number(current.opt("pressure_msl"));
        double meters = current.optDouble("visibility", -1);
        visibility = meters < 0 ? -1 : (int) Math.round(meters / 1000.0);
        if (air != null) {
            aqi = number(air.opt("us_aqi"));
            pm25 = number(air.opt("pm2_5"));
            pm10 = number(air.opt("pm10"));
        }

        JSONObject hourly = forecast.getJSONObject("hourly");
        JSONArray ht = hourly.getJSONArray("time");
        JSONArray temperatures = hourly.getJSONArray("temperature_2m");
        for (int i = 0; i < Math.min(384, ht.length()); i++) {
            if (temperatures.isNull(i) || ht.isNull(i)) continue;
            Hour h = new Hour();
            h.time = ht.getLong(i) * 1000L;
            h.temp = number(temperatures.get(i));
            h.code = item(hourly, "weather_code", i);
            h.rain = item(hourly, "precipitation_probability", i);
            h.wind = item(hourly, "wind_speed_10m", i);
            h.night = item(hourly, "is_day", i) == 0;
            hours.add(h);
        }
        JSONObject daily = forecast.getJSONObject("daily");
        JSONArray dt = daily.getJSONArray("time");
        JSONArray low = daily.getJSONArray("temperature_2m_min");
        JSONArray high = daily.getJSONArray("temperature_2m_max");
        for (int i = 0; i < Math.min(15, dt.length()); i++) {
            if (low.isNull(i) || high.isNull(i) || dt.isNull(i)) continue;
            Day d = new Day();
            // Open-Meteo uses a fixed response offset for its day boundaries.
            // Rebuild local midnight under the actual IANA rules, including DST.
            LocalDate local = LocalDate.ofEpochDay(Math.floorDiv(dt.getLong(i) + offset, 86400L));
            d.time = local.atStartOfDay(cityZone).toInstant().toEpochMilli();
            d.low = number(low.get(i));
            d.high = number(high.get(i));
            d.code = item(daily, "weather_code", i);
            d.rain = item(daily, "precipitation_probability_max", i);
            d.uv = item(daily, "uv_index_max", i);
            d.wind = item(daily, "wind_speed_10m_max", i);
            d.sunrise = sun(daily, "sunrise", i);
            d.sunset = sun(daily, "sunset", i);
            days.add(d);
        }
        if (hours.isEmpty() || days.isEmpty() || stamp <= 0) throw new IOException("没有可用的天气预报");
    }

    /** Preserve the original arrays so the same unit conversion applies after a cache hit. */
    public String json() {
        try {
            return new JSONObject().put("city", city.object()).put("stamp", stamp)
                    .put("forecast", forecast).put("air", air).toString();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    public static Weather parse(String raw) throws Exception {
        JSONObject cache = new JSONObject(raw);
        return new Weather(City.parse(cache.getJSONObject("city").toString()), cache.getLong("stamp"),
                cache.getJSONObject("forecast"), cache.optJSONObject("air"));
    }

    private static String compact(String text) {
        return text.replaceAll("[\\s·，,]", "").replace("特别行政区", "")
                .replace("维吾尔自治区", "").replace("壮族自治区", "")
                .replace("回族自治区", "").replace("自治区", "")
                .replace("省", "").replace("市", "");
    }

    private static String shortName(String name) {
        return name.length() > 2 ? name.replaceFirst("(新区|区|县|市)$", "") : name;
    }

    private static String normalize(String name) {
        return name.replace('臺','台').replace('灣','湾').replace('區','区')
                .replace('龍','龙').replace('黃','黄').replace('東','东').replace('離','离')
                .replace('門','门').replace('觀','观').replace('縣','县').replace('廣','广')
                .replace('倫','伦').replace('紐','纽').replace('約','约').replace('蘭','兰');
    }

    // Kept out of the Activity lifecycle. Read and normalize once, on a search worker.
    private static final class Place {
        final City city;
        final String key, full, province, area;
        Place(City city) {
            this.city = city;
            key = shortName(compact(city.name));
            int separator = city.region.indexOf('·');
            province = compact(separator < 0 ? city.region : city.region.substring(0, separator));
            area = compact(city.region);
            full = area + key;
        }
    }

    private static List<Place> index;

    private static synchronized List<Place> localIndex() {
        if (index != null) return index;
        List<Place> items = new ArrayList<>();
        if (assets == null) return items;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(assets.open("cities.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                String[] row = line.split("\t", -1);
                if (row.length != 4) continue;
                try {
                    items.add(new Place(new City(row[0], row[1],
                            Double.parseDouble(row[2]), Double.parseDouble(row[3]))));
                } catch (IllegalArgumentException ignored) { }
            }
        } catch (IOException ignored) {
            // Online geocoding is still available without the optional local index.
        }
        index = items;
        return index;
    }

    // These are city centers, not boundaries. Keep the actual weather coordinates.
    static City nearby(double lat, double lon) {
        double best = 8 * 8, scale = 111 * Math.cos(Math.toRadians(lat));
        City nearest = null;
        for (Place place : localIndex()) {
            double x = (place.city.lon - lon) * scale, y = (place.city.lat - lat) * 111;
            double distance = x*x + y*y;
            if (distance < best) { best = distance; nearest = place.city; }
        }
        return nearest == null ? new City("当前位置", "", lat, lon)
                : new City(nearest.name + "附近", nearest.region, lat, lon);
    }

    Weather forCity(City label) throws Exception {
        return new Weather(label, stamp, forecast, air);
    }

    private static void add(List<City> result, City city) {
        for (City previous : result) {
            if (Math.abs(previous.lat - city.lat) < 0.055 && Math.abs(previous.lon - city.lon) < 0.055
                    && shortName(previous.name).equals(shortName(city.name))) return;
        }
        if (result.size() < 20) result.add(city);
    }

    /** Matching order: specific local place, administrative area, then GeoNames. */
    public static List<City> search(String query) throws Exception {
        List<City> results = new ArrayList<>(), related = new ArrayList<>();
        if (query == null || query.trim().isEmpty()) return results;
        String raw = normalize(query.trim());
        if (raw.length() > 100) throw new IllegalArgumentException("请输入较短的地名");
        String key = shortName(compact(raw));
        if (key.isEmpty()) return results;
        List<City> alternatives = new ArrayList<>();
        for (Place place : localIndex()) {
            if (place.key.equals(key) || (key.length() > place.key.length() && place.full.endsWith(key))
                    || (place.province + place.key).equals(key)) {
                boolean preferred = raw.endsWith(place.city.name) || raw.endsWith(place.city.name + "市");
                add(preferred ? results : alternatives, place.city);
            } else if (related.size() < 20 && (place.key.startsWith(key)
                    || place.area.startsWith(key) || place.full.contains(key))) {
                add(related, place.city);
            }
        }
        for (City city : alternatives) add(results, city);
        boolean local = !results.isEmpty();
        for (City c : related) add(results, c);
        if (local || key.length() < 2 || raw.endsWith("省") && !results.isEmpty()) return results;

        boolean chinese = raw.matches(".*[\\u3400-\\u9fff].*");
        String target = raw;
        if (chinese) {
            String place = raw.replaceFirst("[市区县]$", "");
            String stripped = place.replaceFirst("^.+[省市]", "");
            target = stripped.length() > 1 ? stripped : raw;
            // Some Chinese exonyms only resolve in a different script in GeoNames.
            switch (target) {
                case "伦敦": target = "London, GB"; break;
                case "纽约": target = "New York, US"; break;
                case "东京": target = "Tokyo, JP"; break;
                case "巴黎": target = "Paris, FR"; break;
                case "首尔": target = "Seoul, KR"; break;
                case "新加坡": target = "Singapore"; break;
                case "洛杉矶": target = "Los Angeles, US"; break;
                case "旧金山": target = "San Francisco, US"; break;
                case "悉尼": target = "Sydney, AU"; break;
                default: break;
            }
        }
        JSONObject response;
        try {
            response = request(GEO + URLEncoder.encode(target, "UTF-8"), 5000);
        } catch (IOException | JSONException e) {
            if (!results.isEmpty()) return results;
            throw e;
        }
        JSONArray places = response.optJSONArray("results");
        if (places == null) return results;
        List<City> others = new ArrayList<>();
        for (int i = 0; i < places.length(); i++) {
            JSONObject p = places.optJSONObject(i);
            if (p == null) continue;
            String name = normalize(p.optString("name", "").trim());
            String feature = p.optString("feature_code", "");
            if (name.isEmpty() || name.equals("null") || !feature.isEmpty()
                    && !feature.startsWith("PPL") && !feature.startsWith("ADM")
                    && !feature.startsWith("PCL")) continue;
            String admin = normalize(p.optString("admin1", ""));
            String town = normalize(p.optString("admin2", ""));
            String country = normalize(p.optString("country", ""));
            String cc = p.optString("country_code", "");
            boolean domestic = cc.equals("CN") || cc.equals("HK") || cc.equals("MO") || cc.equals("TW");
            String region = admin;
            if (domestic && !town.isEmpty() && !compact(town).equals(compact(admin))
                    && !compact(town).equals(compact(name))) region = join(region, town);
            if (!domestic || region.isEmpty()) region = join(region, country);
            double lat = p.optDouble("latitude"), lon = p.optDouble("longitude");
            if (!(Math.abs(lat) <= 90 && Math.abs(lon) <= 180)) continue;
            City city = new City(name, region, lat, lon);
            boolean matches = chinese && domestic && (compact(region) + shortName(name)).endsWith(key);
            add(matches ? results : others, city);
        }
        for (City city : others) add(results, city);
        return results;
    }

    private static String join(String a, String b) {
        if (a.isEmpty()) return b;
        return b.isEmpty() || a.equals(b) ? a : a + " · " + b;
    }
}

