package cn.local.skybook;
import android.graphics.Color;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
public final class Look {
    static final String[] NAMES={"经典","黑夜","唐风","像素","多彩","折纸","花园","童趣"};
    private static final int[] BG={0xfff8f7f4,0xff272932,0xfffcf9f2,0xffd7d8cd,0xff318bbe,0xfff7f6f3,0xfff8f8f2,0xfffffbef};
    private static final int[] FG={0xff413934,0xfffaf9fa,0xff493930,0xff242824,0xffffffff,0xff303e51,0xff264d46,0xff685036};
    private static final int[] ACC={0xff94754e,0xfff5c85e,0xffae4939,0xff314031,0xfffff1ac,0xff997045,0xff427968,0xffb36b36};
    private static final int[] SM={0xff857c72,0xffb9becf,0xff8c7864,0xff4a5147,0xffedf8ff,0xff6c7880,0xff66817b,0xff8f765a};
    private static final int[] CARD={0xffffffff,0xff32353f,0xfffffefa,0xffe6e7dc,0xff287dab,0xffffffff,0xffffffff,0xfffffefa};
    public static int bg(int t){return BG[t];}
    public static int ink(int t){return FG[t];}
    public static int sub(int t){return SM[t];}
    public static int accent(int t){return ACC[t];}
    public static int panel(int t){return CARD[t];}
    public static int alpha(int color,int a){return (color&0xffffff)|(a<<24);}
    public static String desc(int c){
        switch(c){
            case 0:return "晴"; case 1:return "晴间多云";case 2:return "多云";case 3:return "阴";
            case 45:return "雾";case 48:return "冻雾";case 51:case 53:case 55:return "毛毛雨";
            case 56:case 57:case 66:case 67:return "冻雨";
            case 61:return "小雨";case 63:return "中雨";case 65:return "大雨";
            case 71:return "小雪";case 73:return "中雪";case 75:return "大雪";
            case 77:return "雪粒";case 80:case 81:return "阵雨";case 82:return "强阵雨";
            case 85:case 86:return "阵雪";case 95:return "雷阵雨";case 96:case 99:return "雷雨冰雹";
            default:return "暂无";
        }
    }
    public static String aqi(int i){return i<0?"暂无":i<=50?"优":i<=100?"良":i<=150?"敏感人群不健康":i<=200?"不健康":i<=300?"非常不健康":"危险";}
    public static int aqiColor(int i){return i<0?0xffabaeae:i<=50?0xff9bc24a:i<=100?0xffe8bb38:i<=150?0xffe78a49:i<=200?0xffcb5050:i<=300?0xff8d5799:0xff782c44;}
    static String wind(int degree){return degree<0?"":new String[]{"北","东北","东","东南","南","西南","西","西北"}[((degree+22)/45)%8]+"风";}
    static String fmt(Weather w,long millis,String p){
        if(millis<=0)return "—";
        return DateTimeFormatter.ofPattern(p,Locale.CHINA).format(Instant.ofEpochMilli(millis).atZone(ZoneId.of(w.zone)));
    }
    static String uv(int v){return v<0?"暂无":v<=2?"弱":v<=5?"中等":v<=7?"强":v<=10?"很强":"极强";}
    static String range(Weather.Day d){return d.low+" - "+d.high+"°C";}
    static String pc(int i){return i<0?"—":i+"%";}
    static String stale(Weather w){
        if(w==null)return "";
        long age=(System.currentTimeMillis()-w.stamp)/60000;
        if(age>120) return fmt(w,w.stamp,"M/d HH:mm")+" 缓存";
        return fmt(w,w.stamp,"HH:mm")+" 更新";
    }
}
