package cn.local.skybook;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One coordinate system for the in-app preview and the actual launcher snapshot. */
final class SkyPanel {
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final int START = 0, CENTER = 1, END = 2;
    private final Canvas c;
    private final TextPaint pen = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final int theme, bg, fg, sub, accent, hairline;
    private final float w, h, scale;
    private final long now = System.currentTimeMillis();
    private final List<Weather.Day> days = new ArrayList<>();
    private Weather weather;
    private ZoneId zone;
    private LocalDate today;

    SkyPanel(Bitmap canvas, int theme, int cells) {
        this.theme = theme;
        bg = Look.bg(theme);
        fg = Look.ink(theme);
        sub = Look.sub(theme);
        accent = Look.accent(theme);
        hairline = Look.alpha(fg, 30);
        c = new Canvas(canvas);
        scale = Math.min(canvas.getWidth() / (cells == 2 ? 156f : 332f),
                canvas.getHeight() / (cells == 8 ? 332f : 156f));
        c.scale(scale, scale);
        w = canvas.getWidth() / scale;
        h = canvas.getHeight() / scale;
    }

    static String description(Weather a, Weather.City selected) {
        if (a == null || a.city == null) return selected == null ? "点按选择城市，查看天气" : selected.name + "，天气待更新";
        return a.city.name + "，" + Look.desc(a.code) + "，" + a.temp + " 摄氏度"
                + (a.aqi < 0 ? "" : "，美标空气质量指数 " + a.aqi + "，" + Look.aqi(a.aqi));
    }

    private static ZoneId timezone(Weather a) {
        try { return ZoneId.of(a.zone); }
        catch (RuntimeException ignored) { return ZoneId.systemDefault(); }
    }

    private static String time(long value, ZoneId zone, String pattern) {
        if (value <= 0) return "—";
        return DateTimeFormatter.ofPattern(pattern, Locale.CHINA)
                .format(Instant.ofEpochMilli(value).atZone(zone));
    }

    private static String degree(int n) { return n + "°"; }
    private static String value(int n) { return n >= 0 ? String.valueOf(n) : "—"; }
    private LocalDate date(long at) { return Instant.ofEpochMilli(at).atZone(zone).toLocalDate(); }

    void paint(Weather a, Weather.City selected, List<Weather> cities, int cells, int mode) {
        float r = Math.min(26, Math.min(w, h) * .155f);
        rect(0, 0, w, h, r, bg);
        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, w, h), r, r, Path.Direction.CW);
        c.clipPath(clip);
        if (a == null || a.city == null) {
            pin(w / 2, h * .29f, 22, accent);
            center(selected == null ? "还没有天气数据" : selected.name, w / 2, h * .53f, 16, fg, true, w - 24);
            center(selected == null ? "轻点选择城市并更新" : "天气待更新 · 轻点查看", w / 2, h * .72f, 12, sub, false, w - 24);
            return;
        }
        weather = a;
        zone = timezone(a);
        today = date(now);
        if (a.days != null) for (Weather.Day d : a.days) {
            if (d != null && d.time > 0 && !date(d.time).isBefore(today)) days.add(d);
        }
        if (cells == 8) large();
        else if (cells == 4) {
            if (mode == 3) world(cities);
            else if (mode == 1 || mode == 2) band(mode == 2);
            else wide();
        } else {
            heading(13, w - 13, h * .124f, true);
            if (mode == 1) three();
            else if (mode == 2) air();
            else if (mode == 3) living();
            else small();
        }
    }

    private void brush(int color) {
        pen.setShader(null);
        pen.setStyle(Paint.Style.FILL);
        pen.setColor(color);
    }

    private void rect(float l, float t, float r, float b, float rad, int color) {
        brush(color);
        c.drawRoundRect(l, t, r, b, rad, rad, pen);
    }

    private void rule(float x, float y, float x2, float y2) {
        brush(hairline);
        pen.setStrokeWidth(.72f);
        c.drawLine(x, y, x2, y2, pen);
    }

    private void label(String txt, float x, float y, float size, int color,
                       boolean medium, float maxWidth, int align) {
        if (txt == null || txt.isEmpty() || maxWidth <= 1) return;
        brush(color);
        pen.setTypeface(medium ? MEDIUM : REGULAR);
        pen.setTextAlign(align == START ? Paint.Align.LEFT : align == END ? Paint.Align.RIGHT : Paint.Align.CENTER);
        pen.setTextSize(size);
        float measured = pen.measureText(txt);
        if (measured > maxWidth) {
            pen.setTextSize(Math.max(size * .82f, size * maxWidth / measured));
            txt = TextUtils.ellipsize(txt, pen, maxWidth, TextUtils.TruncateAt.END).toString();
        }
        c.drawText(txt, x, y - (pen.ascent() + pen.descent()) / 2, pen);
    }
    private void center(String s, float x, float y, float sz, int color, boolean medium, float width) {
        label(s, x, y, sz, color, medium, width, CENTER);
    }
    private void icon(int code, boolean night, float x, float y, float size) {
        if (code < 0) return;
        int save = c.save();
        // Art chooses fine details by the available pixel count.
        c.scale(1f / scale, 1f / scale);
        Art.draw(c, theme, code, night, x * scale, y * scale, size * scale);
        c.restoreToCount(save);
    }
    private void pin(float x, float y, float size, int color) {
        int saved = c.save();
        c.translate(x, y);
        c.scale(size / 16, size / 16);
        Path p = new Path();
        p.setFillType(Path.FillType.EVEN_ODD);
        p.moveTo(0, 7.7f);
        p.cubicTo(-1.7f, 5.7f, -5.65f, 1.25f, -5.65f, -2);
        p.cubicTo(-5.65f, -9.6f, 5.65f, -9.6f, 5.65f, -2);
        p.cubicTo(5.65f, 1.25f, 1.7f, 5.7f, 0, 7.7f);
        p.close();
        p.addCircle(0, -2, 2.25f, Path.Direction.CW);
        brush(color);
        c.drawPath(p, pen);
        c.restoreToCount(saved);
    }
    private String stamp(Weather a, boolean shortForm) {
        if (a.stamp <= 0) return "待更新";
        ZoneId z = timezone(a);
        LocalDate then = Instant.ofEpochMilli(a.stamp).atZone(z).toLocalDate();
        LocalDate local = Instant.ofEpochMilli(now).atZone(z).toLocalDate();
        if (!then.equals(local)) return time(a.stamp, z, shortForm ? "M/d '缓存'" : "M/d HH:mm '缓存'");
        boolean old = now - a.stamp > 7_200_000L;
        return time(a.stamp, z, "HH:mm") + (old ? " 缓存" : shortForm ? "" : " 更新");
    }
    private boolean stale(Weather a) {
        return a.stamp <= 0 || now - a.stamp > 7_200_000L
                || !Instant.ofEpochMilli(now).atZone(timezone(a)).toLocalDate()
                           .equals(Instant.ofEpochMilli(a.stamp).atZone(timezone(a)).toLocalDate());
    }
    private void heading(float left, float right, float y, boolean compact) {
        String s = stamp(weather, compact);
        float textSize = compact ? 10.3f : 11.5f;
        pen.setTypeface(REGULAR);
        pen.setTextSize(textSize);
        float reserved = Math.min((right - left) * .52f, pen.measureText(s) + 1);
        pin(left + 5, y, compact ? 12.4f : 14, sub);
        label(weather.city.name, left + 15, y, compact ? 14.3f : 16, fg, true,
                right - left - reserved - 20, START);
        label(s, right, y, textSize, stale(weather) ? accent : sub, false, reserved, END);
    }
    private void chip(float x, float y, float avail, int aq, boolean full) {
        if (aq < 0) {
            center("空气数据暂无", x, y, 10.8f, sub, false, avail);
            return;
        }
        int color = Look.aqiColor(aq);
        int text = Color.luminance(color) > .34f ? 0xff242927 : Color.WHITE;
        String quality = Look.aqi(aq);
        String info = (full ? "美标 AQI " : "美标 ") + aq;
        if (quality.length() <= 2) info = quality + "  " + info;
        pen.setTypeface(MEDIUM);
        float fs = full ? 11 : 10.5f;
        pen.setTextSize(fs);
        float width = Math.min(avail, pen.measureText(info) + 16);
        float hh = full ? 10.5f : 9.2f;
        rect(x - width/2, y - hh, x + width/2, y + hh, hh, color);
        center(info, x, y, fs, text, true, width - 10);
    }
    private Weather.Day currentDay() {
        return !days.isEmpty() && date(days.get(0).time).equals(today) ? days.get(0) : null;
    }
    private String range() {
        Weather.Day d = currentDay();
        return d == null ? "体感 " + degree(weather.feels) : degree(d.low) + " – " + degree(d.high);
    }
    private String dayName(Weather.Day day) {
        LocalDate d = date(day.time);
        if (d.equals(today)) return "今天";
        if (d.equals(today.plusDays(1))) return "明天";
        return "周" + "一二三四五六日".charAt(d.getDayOfWeek().getValue() - 1);
    }
    private List<Weather.Day> future(int n) {
        int start = currentDay() == null ? 0 : 1;
        return days.subList(start, Math.min(start + n, days.size()));
    }

    private void small() {
        icon(weather.code, weather.night, w * .5f, h * .436f, Math.min(w * .75f, h * .555f));
        center(Look.desc(weather.code) + "  " + degree(weather.temp), w/2, h*.742f, 17, fg, true, w-18);
        if (weather.aqi >= 0) chip(w/2, h*.891f, w-30, weather.aqi, true);
        else center(range(), w/2, h*.886f, 13, sub, false, w-30);
    }
    private void three() {
        icon(weather.code, weather.night, w*.274f, h*.373f, Math.min(w*.42f,h*.36f));
        center(degree(weather.temp), w*.711f, h*.317f, 24, fg, true, w*.43f);
        center(Look.desc(weather.code), w*.702f, h*.472f, 12, sub, false, w*.43f);
        rule(13,h*.58f,w-13,h*.58f);
        List<Weather.Day> list = future(3);
        if (list.isEmpty()) center("预报待更新", w/2, h*.76f, 12, sub, false, w-20);
        for (int i=0; i<list.size(); i++) {
            Weather.Day d = list.get(i);
            float col = (w-12)/list.size(), x = 6+col*(i+.5f);
            center(dayName(d),x,h*.66f,10.5f,sub,false,col);
            icon(d.code,false,x,h*.778f,Math.min(25,col*.65f));
            center(degree(d.low)+" "+degree(d.high),x,h*.913f,11.7f,fg,true,col-1);
        }
    }
    private void air() {
        int aqi = weather.aqi;
        int col = Look.aqiColor(aqi);
        float cx=w/2, cy=h*.505f, radius=Math.min(w*.31f,h*.254f);
        RectF arc = new RectF(cx-radius,cy-radius,cx+radius,cy+radius);
        brush(Look.alpha(fg, 22));
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(5.3f);
        pen.setStrokeCap(Paint.Cap.ROUND);
        c.drawArc(arc,160,220,false,pen);
        if (aqi >= 0) {
            pen.setColor(col);
            c.drawArc(arc,160,220*Math.min(aqi,300)/300f,false,pen);
        }
        center("美标 AQI",cx,h*.365f,10,sub,false,radius*1.75f);
        center(value(aqi),cx,h*.512f,26,fg,true,radius*1.68f);
        center(Look.aqi(aqi),cx,h*.667f,12.6f,fg,true,w-20);
        rule(13,h*.758f,w-13,h*.758f);
        center("PM2.5   "+value(weather.pm25),w*.268f,h*.865f,11.2f,fg,true,w*.42f);
        center("PM10   "+value(weather.pm10),w*.749f,h*.865f,11.2f,fg,true,w*.41f);
    }
    private void living() {
        icon(weather.code,weather.night,w*.256f,h*.314f,Math.min(h*.245f,w*.292f));
        center(Look.desc(weather.code)+"  "+degree(weather.temp),w*.649f,h*.314f,14.7f,fg,true,w*.56f);
        Weather.Day d = currentDay();
        int rain = d == null ? -1 : d.rain;
        String clothes = weather.feels >= 26 ? "短袖" : weather.feels >= 20 ? "长袖"
                : weather.feels >= 12 ? "薄外套" : weather.feels >= 4 ? "厚外套" : "冬装";
        String[] titles = {"穿衣", "紫外线", "降水概率"};
        String[] info = {clothes,weather.uv < 0 ? "—" : Look.uv(weather.uv)+" "+weather.uv,Look.pc(rain)};
        for (int i=0;i<3;i++) {
            float y = h*(.54f+i*.162f);
            rule(14,y-h*.081f,w-14,y-h*.081f);
            label(titles[i],15,y,12.5f,sub,false,w*.43f,START);
            label(info[i],w-15,y,13.5f,i==1?accent:fg,true,w*.42f,END);
        }
    }

    private void wide() {
        float split = w * .558f;
        heading(15,split-14,h*.154f,true);
        rule(split,h*.113f,split,h*.887f);
        float x = split*.724f, span=split*.475f;
        icon(weather.code,weather.night,split*.244f,h*.573f,Math.min(split*.532f,h*.64f));
        center(Look.desc(weather.code), x, h*.351f, 15,fg,true,span);
        center(degree(weather.temp), x, h*.522f, 25.5f,fg,true,span);
        center(range(),x,h*.683f,13,sub,false,span);
        chip(x,h*.847f,span,weather.aqi,false);
        List<Weather.Day> next = future(4);
        float right=w-split;
        if (next.isEmpty()) center("预报待更新",split+right*.5f,h*.5f,13,sub,false,right-20);
        for (int i=0;i<next.size();i++) {
            Weather.Day d = next.get(i);
            float y = h*(.082f+.836f*(i+.5f)/next.size());
            label(dayName(d),split+right*.091f,y,13,fg,false,right*.22f,START);
            icon(d.code,false,split+right*.394f,y,Math.min(right*.22f,h*.193f));
            label(degree(d.low),split+right*.705f,y,14,sub,false,right*.195f,END);
            label(degree(d.high),split+right*.902f,y,14.5f,fg,true,right*.192f,END);
        }
    }

    private void band(boolean hourly) {
        heading(15,w*.455f,h*.155f,true);
        icon(weather.code,weather.night,w*.53f,h*.15f,Math.min(32,h*.225f));
        center(Look.desc(weather.code)+"  "+degree(weather.temp),w*.72f,h*.155f,15,fg,true,w*.265f);
        label(hourly?"逐时":"逐日",w-15,h*.155f,11.5f,accent,true,w*.102f,END);
        rule(15,h*.288f,w-15,h*.288f);
        List<Weather.Hour> hours = new ArrayList<>();
        if (hourly && weather.hours != null) for (Weather.Hour t : weather.hours) {
            if (t != null && t.time > now) hours.add(t);
            if (hours.size() == 6) break;
        }
        List<Weather.Day> next = future(6);
        int n=hourly?hours.size():next.size();
        if (n==0) center("预报待更新",w/2,h*.62f,14,sub,false,w-36);
        for (int i=0;i<n;i++) {
            float col=(w-20)/n,x=10+col*(i+.5f);
            if (hourly) {
                Weather.Hour t = hours.get(i);
                center(time(t.time,zone,"HH:mm"),x,h*.397f,12,sub,false,col-2);
                icon(t.code,t.night,x,h*.588f, Math.min(38,col*.77f));
                center(degree(t.temp),x,h*.779f,16.5f,fg,true,col);
                if(t.rain>=0) center(t.rain+"%",x,h*.90f,10.8f,t.rain>=40?accent:sub,false,col);
            } else {
                Weather.Day d=next.get(i);
                center(dayName(d),x,h*.398f,13,sub,false,col);
                icon(d.code,false,x,h*.611f,Math.min(44,col*.84f));
                center(degree(d.low)+" "+degree(d.high),x,h*.844f,13.2f,fg,true,col-1);
            }
        }
    }

    private void world(List<Weather> cities) {
        List<Weather> all = new ArrayList<>();
        all.add(weather);
        if (cities != null) for (Weather item : cities) {
            if (item==null || item.city==null) continue;
            boolean duplicate=false;
            for (Weather v:all) {
                if (v.city.lat==item.city.lat && v.city.lon==item.city.lon) { duplicate=true; break; }
            }
            if (!duplicate) all.add(item);
            if (all.size()==4) break;
        }
        if (all.size()==1) {
            heading(16,w-16,h*.151f,false);
            icon(weather.code,weather.night,w*.192f,h*.519f,Math.min(97,h*.57f));
            center(weather.city.name+"  "+degree(weather.temp),w*.604f,h*.419f,22,fg,true,w*.48f);
            center(Look.desc(weather.code)+"   "+range(),w*.604f,h*.636f,14,sub,false,w*.57f);
            center("在应用中添加城市，比较各地天气",w/2,h*.863f,12,sub,false,w-24);
            return;
        }
        rule(w/2,12,w/2,h-12);
        if (all.size()>=3) rule(15,h/2,w-15,h/2);
        float cw = w*.5f, ch = all.size()>=3?h*.5f:h;
        for (int i=0; i<all.size();i++) {
            Weather v = all.get(i);
            float left = i % 2 * cw, mid = (i/2+.5f)*ch;
            if (all.size()==2) {
                center(v.city.name,left+cw*.5f,ch*.153f,16,fg,true,cw-24);
                icon(v.code,v.night,left+cw*.5f,ch*.421f,Math.min(63,cw*.48f));
                center(Look.desc(v.code)+"  "+degree(v.temp),left+cw*.5f,ch*.699f,16,fg,true,cw-22);
                center(stamp(v,false),left+cw*.5f,ch*.861f,11.3f,stale(v)?accent:sub,false,cw-22);
            } else {
                icon(v.code,v.night,left+cw*.213f,mid,Math.min(cw*.342f,ch*.78f));
                label(v.city.name,left+cw*.402f,mid-11,14,fg,true,cw*.52f,START);
                label(degree(v.temp),left+cw*.402f,mid+11,16,fg,true,cw*.20f,START);
                label(stamp(v,true),left+cw*.92f,mid+11,10.4f,stale(v)?accent:sub,false,cw*.31f,END);
            }
        }
        if (all.size()==3) center("添加更多城市",w*.75f,h*.75f,13,sub,false,cw-20);
    }

    private void large() {
        heading(19,w-19,h*.079f,false);
        icon(weather.code,weather.night,w*.223f,h*.256f, Math.min(w*.378f,h*.322f));
        float start=w*.411f;
        label(degree(weather.temp),start,h*.202f,38,fg,true,w*.25f,START);
        label(Look.desc(weather.code),w*.936f,h*.18f,16.2f,fg,true,w*.267f,END);
        label(range(),w*.936f,h*.252f,13.3f,sub,false,w*.267f,END);
        String info="体感 "+degree(weather.feels);
        if (weather.humidity>=0) info+="    湿度 "+weather.humidity+"%";
        label(info,start,h*.313f,13f,sub,false,w*.53f,START);
        if (weather.aqi>=0) chip(start+46,h*.398f,92,weather.aqi,true);
        if (weather.wind>=0) {
            String wind = Look.wind(weather.direction) + " " + weather.wind + " km/h";
            label(wind,w*.936f,h*.397f,11.1f,sub,false,w*.228f,END);
        }
        rule(18,h*.46f,w-18,h*.46f);
        int n=Math.min(7,days.size());
        if (n==0) {
            center("预报待更新",w/2,h*.717f,14,sub,false,w-40);
            return;
        }
        float[] x=new float[n], upper=new float[n], lower=new float[n];
        int max=Integer.MIN_VALUE,min=Integer.MAX_VALUE;
        for (int i=0;i<n;i++) {
            Weather.Day d=days.get(i);
            max=Math.max(max,d.high);
            min=Math.min(min,d.low);
        }
        float domain=Math.max(5,max-min);
        float mid=(min+max)*.5f;
        for (int i=0;i<n;i++) {
            Weather.Day d=days.get(i);
            float col = (w-25)/n;
            x[i]=12.5f+(i+.5f)*col;
            boolean first = date(d.time).equals(today);
            center(dayName(d),x[i],h*.526f,13,first?accent:fg,first,col);
            icon(d.code,false,x[i],h*.62f,Math.min(35,col*.85f));
            upper[i]=h*(.817f-(d.high-mid)*.155f/domain);
            lower[i]=h*(.817f-(d.low-mid)*.155f/domain);
        }
        int warm=theme==4?0xffffe69b:theme==1?0xffffb676:theme==3?fg:0xffd98145;
        int cool=theme==4?0xffcfefff:theme==1?0xff8fcaec:theme==3?accent:0xff5796be;
        if (n>1) {
            Path ribbon=curve(x,upper);
            ribbon.lineTo(x[n-1],lower[n-1]);
            for(int i=n-1;i>0;i--) {
                float ctr=(x[i]+x[i-1])*.5f;
                ribbon.cubicTo(ctr,lower[i],ctr,lower[i-1],x[i-1],lower[i-1]);
            }
            ribbon.close();
            brush(fg);
            pen.setShader(new LinearGradient(0,h*.73f,0,h*.898f,
                    new int[]{Look.alpha(warm,55),Look.alpha(warm,18),Look.alpha(cool,43)},
                    new float[]{0,.54f,1},Shader.TileMode.CLAMP));
            c.drawPath(ribbon,pen);
            line(x,upper,warm);
            line(x,lower,cool);
        }
        for(int i=0;i<n;i++) {
            Weather.Day d=days.get(i);
            center(degree(d.high),x[i],upper[i]-h*.039f,13.2f,fg,true,w/n-8);
            center(degree(d.low),x[i],lower[i]+h*.039f,12.8f,sub,true,w/n-8);
            dot(x[i],upper[i],warm);
            dot(x[i],lower[i],cool);
        }
    }
    private static Path curve(float[] x,float[] y) {
        Path path=new Path();
        path.moveTo(x[0],y[0]);
        for(int i=1;i<x.length;i++) {
            float ctr=(x[i]+x[i-1])*.5f;
            path.cubicTo(ctr,y[i-1],ctr,y[i],x[i],y[i]);
        }
        return path;
    }
    private void line(float[] x, float[] y, int color) {
        brush(color);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(1.75f);
        c.drawPath(curve(x,y),pen);
    }
    private void dot(float x, float y, int color) {
        brush(color);
        c.drawCircle(x,y,3.2f,pen);
        brush(bg);
        c.drawCircle(x,y,1.48f,pen);
    }
}
