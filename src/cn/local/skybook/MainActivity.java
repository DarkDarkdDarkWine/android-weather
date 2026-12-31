package cn.local.skybook;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.icu.text.Transliterator;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.time.*;
import java.util.List;
import cn.local.skybook.Cities.Refresh;
import static cn.local.skybook.Look.*;

public class MainActivity extends Base {
    private LinearLayout root,frame,body;
    private ScrollView sc;
    private Cities cities;
    private Settings settings;
    private WarningPanel warnings;
    private int tab=0,day=0;
    private boolean working,hasError;
    private String status="";
    private volatile long op=0;
    private Weather w;
    private Weather.City city;
    private String romanKey="",latin="";
    private final String[] labels={"今日","我的","出游","更多","更换主题","桌面小组件","天气详情","气象预警"};
    private final Handler h=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){sync(false);h.postDelayed(this,60000);}};
    private int originalTop,originalBottom;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);Weather.init(getApplicationContext());palette();
        frame=box(V);frame.setGravity(Gravity.CENTER_HORIZONTAL);
        frame.setOnApplyWindowInsetsListener((v,in)->{
            originalTop=in.getSystemWindowInsetTop(); originalBottom=in.getSystemWindowInsetBottom();
            v.setPadding(in.getSystemWindowInsetLeft(),originalTop,in.getSystemWindowInsetRight(),originalBottom);return in;
        });
        root=box(V);add(frame,root,wide,M);setContentView(frame);
        cities=new Cities(this);settings=new Settings(this);warnings=new WarningPanel(this);
        if(state!=null){tab=state.getInt("tab");day=state.getInt("day");warnings.back=state.getInt("warningBack");}
        else if(Warnings.ACTION.equals(getIntent().getAction()))tab=7;
        Store.schedule(this);render(false);
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("tab",tab);out.putInt("day",day);out.putInt("warningBack",warnings.back);}
    @Override protected void onResume(){
        super.onResume();
        if(Store.current(this)!=w || Store.following(this) || tab==3 || tab==7 || warnings.changed())render(true);
        sync(false);h.postDelayed(tick,60000);
    }
    @Override protected void onPause(){h.removeCallbacks(tick);super.onPause();}
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        if(Warnings.ACTION.equals(i.getAction())){warnings.back=0;go(7);}
        else{go(0);sync(false);}
    }
    @Override public void onBackPressed(){if(tab==0)super.onBackPressed();else go(tab==4||tab==5?3:tab==7?warnings.back:0);}
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] res){
        super.onRequestPermissionsResult(code,names,res);
        boolean yes=res.length!=0&&res[0]==PackageManager.PERMISSION_GRANTED;
        if(code==41){if(LocationFix.allowed(this,false))cities.locate();else toast("未开启定位，可手动添加城市");}
        if(code==42){Store.p(this).edit().putBoolean("digest",yes).apply();if(!yes)toast("未开启通知");render(true);}
        if(code==43)render(true);
        if(code==WarningPanel.PERMISSION){
            Store.p(this).edit().putBoolean("warningDenied",!yes).apply();
            warnings.permissionResult(yes);
            if(!yes)toast("未开启预警通知，可在系统设置中允许「天气」发送通知");
        }
        if(code==44){
            render(true);
            if(!LocationFix.precise(this))toast("可在系统设置中调整定位精度");
        }
    }
    private void pullRefresh(){
        if(working){toast(status);return;}
        android.util.Log.i("SkyRefresh","pull refresh tab="+tab);
        if(tab==1)refreshAll();else sync(true);
    }
    void choose(Weather.City a){
        cities.cancelLocation();
        Store.choose(this,a);hasError=false;working=false;status="";op++;
        go(0);SkyWidget.refresh(this);syncWeather(true);
    }
    void located(Refresh mode,boolean statusChanged){
        Weather.City next=Store.selected(this);
        boolean moved=city==null || !Store.key(city).equals(Store.key(next));
        if(moved || mode==Refresh.LOCATE){
            hasError=false;working=false;status="";op++;
            SkyWidget.refresh(this);
        }
        if(mode==Refresh.LOCATE)go(0);
        else if(moved || statusChanged || !city.name.equals(next.name))render(true);
        if(mode==Refresh.ALL)refreshSaved(false);else syncWeather(mode!=Refresh.AUTO || moved);
    }
    void refreshAll(){
        if(Store.following(this))cities.refreshLocation(Refresh.ALL);
        else refreshSaved(false);
    }
    void refreshSaved(boolean skipLocation){
        if(!skipLocation)warnings.refresh(true);
        List<Weather.City> list=Store.cities(this);
        if(skipLocation){
            String key=Store.key(Store.selected(this));
            list.removeIf(c->Store.key(c).equals(key));
            if(list.isEmpty()){toast("未获取到新位置，已保留上次天气");return;}
        }
        if(list.isEmpty()||working)return;
        long id=++op;working=true;status="正在更新全部城市…";render(true);
        Store.IO.execute(()->{
            int fail=skipLocation?1:0;
            for(Weather.City a:list){
                if(op!=id) return;
                try{if(!Store.put(this,Store.fetch(a)))fail++;}catch(Exception e){fail++;}
            }
            final int count=fail;
            runOnUiThread(()->{
                if(id!=op||isDestroyed())return;
                working=false;status="";hasError=count!=0&&Store.current(this)==null;SkyWidget.refresh(this);
                android.util.Log.i("SkyRefresh","saved cities updated count="+list.size()+" failures="+count);
                render(true);toast(count==0?"天气已更新":skipLocation&&count==1?"已更新其他城市，当前位置暂不可用":count+" 个城市未能更新");
            });
        });
    }
    void sync(boolean force){
        if(!force && cities.locating())return;
        if(Store.following(this))cities.refreshLocation(force?Refresh.CURRENT:Refresh.AUTO);
        else syncWeather(force);
    }
    private void syncWeather(boolean force){
        Weather.City selected=Store.selected(this);
        if(selected!=null)warnings.refresh(force);
        if(selected==null || working)return;
        Weather old=Store.read(this,selected);
        if(!force&&!Store.due(old,Store.INTERVAL)){
            if(old!=w)render(true);
            return;
        }
        working=true;hasError=false;status="正在更新天气…";long id=++op;
        render(true);
        Store.IO.execute(()->{
            Weather now=null;
            try{Weather result=Store.fetch(selected);if(Store.put(this,result))now=result;}catch(Exception ignored){}
            Weather fresh=now;
            runOnUiThread(()->{
                if(id!=op || isDestroyed())return;
                working=false;hasError=fresh==null;
                status=hasError?"更新失败 · 点击重试":"";
                if(fresh!=null){
                    SkyWidget.refresh(this);
                    android.util.Log.i("SkyRefresh","foreground weather updated force="+force);
                }
                render(true);
                if(force && hasError)toast("暂时无法更新天气，请检查网络");
            });
        });
    }
    void go(int page){tab=page;render(false);if(page==7)sync(false);}
    boolean showingWarnings(){return tab==7;}
    private String roman(Weather.City c){
        if(romanKey.equals(c.name))return latin;
        romanKey=c.name;
        try{
            String name=c.name.replaceFirst("[市区县]$","");
            String s=Transliterator.getInstance("Han-Latin; NFD; [:Nonspacing Mark:] Remove; NFC").transliterate(name).replace(" ","");
            latin=s.length()>0?Character.toUpperCase(s.charAt(0))+s.substring(1):name;
        }catch(Exception e){latin=c.region;}
        if(latin.equals(c.name))latin=c.region;
        return latin;
    }
    void render(boolean keep){
        if(isFinishing()||isDestroyed())return;
        int old=keep&&sc!=null?sc.getScrollY():0;
        palette();root.removeAllViews();frame.setBackgroundColor(bg);
        w=Store.current(this);city=Store.selected(this);
        warnings.load(city);
        if(tab==6 && (w==null||day>=w.days.size()))tab=0;
        LinearLayout bar=box(H);pad(bar,10,2,10,2);
        if(tab>=4)add(bar,mini("‹",35,"返回",this::onBackPressed),46,48);
        else{
            View plane=symbol(4,true);plane.setContentDescription("跟随当前位置");
            add(bar,touch(plane,0,23,cities::locate),46,48);
        }
        LinearLayout title=box(V);title.setGravity(C);
        add(title,single(center(tab==0?(city==null?"天气":city.name):tab==1?"我的城市":tab==6?fmt(w,w.days.get(day).time,"M月d日  E"):labels[tab],18,ink,true)),M,W);
        String progress=working?status:cities.locating()&&!cities.locationStatus().isEmpty()?"正在定位…":"";
        if(tab==0 || (tab<=2 && !progress.isEmpty())){
            gap(title,1);
            String subtitle=city==null?"Weather":roman(city);
            if(Store.following(this))subtitle=cities.locationStatus().isEmpty()?"跟随位置 · "+subtitle:cities.locationStatus();
            if(!progress.isEmpty())subtitle=progress;
            add(title,single(center(subtitle,11,ac,false)),M,W);
            if(tab==0)touch(title,0,16,()->go(1));
        }
        grow(bar,title);
        if(tab==0||tab==1){
            View plus=symbol(5,true);plus.setContentDescription("添加城市");add(bar,touch(plus,0,23,cities::search),46,48);
        }else if(tab==2||tab==6||tab==7){
            View refresh=symbol(6,true);refresh.setContentDescription("更新");add(bar,touch(refresh,0,23,()->sync(true)),46,48);
        }else gap(bar,46);
        add(root,bar,M,59);
        sc=tab<=2 && city!=null?new PullScrollView(this,this::pullRefresh):new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);sc.setFillViewport(true);
        body=box(V);pad(body,16,0,16,24);sc.addView(body,new ScrollView.LayoutParams(M,W));grow(root,sc);
        switch(tab){
            case 0: warnings.banner(body);if(w==null)onboarding();else today(); break;
            case 1: cities.panel(body);break;
            case 2: if(w==null)onboarding();else travel();break;
            case 3: more();break;
            case 4: settings.themes(body);break;
            case 5: settings.widgets(body);break;
            case 6: detail();break;
            case 7: warnings.details(body);break;
        }
        if(tab<=3) bottomBar();
        if(old>0){ScrollView saved=sc;sc.post(()->saved.scrollTo(0,old));}
    }
    private void bottomBar(){
        rule(root);
        LinearLayout nav=box(H);pad(nav,5,3,5,4);
        for(int i=0;i<4;i++){
            int id=i;boolean on=tab==i;
            LinearLayout column=box(V);column.setGravity(C);
            add(column,symbol(i,on),M,25);gap(column,3);
            add(column,center(labels[i],12,on?ac:sub,on),M,W);
            touch(column,0,10,()->go(id));pad(column,0,4,0,3);grow(nav,column);
        }
        add(root,nav,M,61);
    }
    private void onboarding(){
        LinearLayout b=box(V);b.setGravity(C);pad(b,15,26,15,15);
        add(b,picture(t,hasError?61:1,false,175),174,174);
        gap(b,16);add(b,center(city==null?"从一座城市开始":city.name,24,ink,true),M,W);gap(b,10);
        add(b,center(city==null?"选择常住地，查看今天和明天的天气":working?"正在获取预报…":"未能获取天气，点下方重新加载",15,sub,false),M,W);
        gap(b,26);
        if(city==null||!working)add(b,button(city==null?"添加城市":"重新加载",true,()->{if(city==null)cities.search();else sync(true);}),M,W);
        if(city==null){gap(b,12);add(b,button("跟随当前位置",false,cities::locate),M,W);}
        gap(b,25);
        TextView privacy=center("开启跟随后，先定位再查天气。\n手动选择城市可停止跟随。",12,sub,false);privacy.setLineSpacing(dp(4),1);
        add(b,privacy,M,W);add(body,b,M,W);
    }
    private void today(){
        boolean both=Store.p(this).getBoolean("two",true);
        boolean todayIsNow=fmt(w,w.days.get(0).time,"yyyyMMdd").equals(fmt(w,System.currentTimeMillis(),"yyyyMMdd"));
        if(!todayIsNow||hasError){
            add(body,touch(stamp("上次更新  "+fmt(w,w.stamp,"M/d HH:mm")+"  ·  轻点重试",soft,ac),soft,6,()->sync(true)),M,36);
        }
        if(both){
            dayRow(0,todayIsNow?"今天":fmt(w,w.days.get(0).time,"M/d"));rule(body);
            if(w.days.size()>1)dayRow(1,todayIsNow?"明天":fmt(w,w.days.get(1).time,"M/d"));
        }else singleDay();
        LinearLayout graph=box(V);graph.setBackground(round(panel,10));add(body,graph,M,W);
        daily(graph,0);
        LinearLayout fine=box(H);pad(fine,0,7,0,7);
        String info=working?status:"实况  "+w.temp+"°   "+desc(w.code)+"   ·   体感 "+w.feels+"°";
        grow(fine,single(tx(info,13,ink,false)));
        TextView update=tx(stale(w)+"  ↻",12,sub,false);
        add(fine,update,W,W);touch(fine,0,8,()->sync(true));add(body,fine,M,46);
        section(body,"逐小时预报","降水概率");hourly(body,-1);
        section(body,"当前实况",w.city.name);metrics(body);
        section(body,"15 日预报","最高 / 最低");
        dailyList(body);
        source(body);
    }
    private void dayRow(int i,String name){
        Weather.Day d=w.days.get(i);
        LinearLayout r=box(H);
        int icon=Math.min(172,(int)(wide*.421f));
        LinearLayout art=box(V);art.setGravity(C);
        add(art,picture(t,d.code,false,icon),icon,icon);grow(r,art,1.02f);
        LinearLayout stats=box(V);pad(stats,12,5,1,5);
        LinearLayout date=box(H);
        add(date,stamp(name,alpha(ac,t==4||t==1?68:44),ac),W,W);
        gap(date,6);add(date,tx(fmt(w,d.time,"M.d  E"),12,sub,false),W,W);
        add(stats,date,M,W);gap(stats,5);
        TextView range=tx(range(d),wide<360?24:28,ink,false);range.setTypeface(Typeface.create(t==3?"monospace":"sans-serif-light",0));
        range.setAutoSizeTextTypeUniformWithConfiguration(17,wide<360?24:29,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        add(stats,single(range),M,38);
        LinearLayout descRow=box(H);add(descRow,tx(desc(d.code),desc(d.code).length()>3?22:28,ink,false),W,W);
        if(i==1 && d.rain>0 && desc(d.code).length()<=3){gap(descRow,7);add(descRow,tx(pc(d.rain),13,sub,false),W,W);}
        add(stats,descRow,M,W);gap(stats,9);
        if(i==0&&w.aqi>=0){
            TextView badge=stamp(w.aqi+"  空气"+aqi(w.aqi)+" · 美标",aqiColor(w.aqi),w.aqi<=100?0xff3f3818:0xffffffff);
            badge.setTextSize(11);add(stats,badge,W,W);
        }else add(stats,tx(i==1&&d.rain>0?"最高风速 "+d.wind+" km/h":"降水概率 "+pc(d.rain),13,sub,false),M,W);
        grow(r,stats,1);touch(r,0,12,()->{day=i;go(6);});pad(r,0,5,0,5);add(body,r,M,W);
    }
    private void singleDay(){
        LinearLayout b=box(V);b.setGravity(C);
        add(b,picture(t,w.code,w.night,190),190,190);
        add(b,center(w.temp+"°  "+desc(w.code),35,ink,false),M,W);gap(b,10);
        add(b,center(range(w.days.get(0))+"    体感 "+w.feels+"°",16,sub,false),M,W);
        if(w.aqi>=0){gap(b,11);add(b,stamp(w.aqi+"  空气"+aqi(w.aqi)+" · 美标",aqiColor(w.aqi),w.aqi<=100?0xff38301e:0xffffffff),W,W);}
        gap(b,19);touch(b,0,14,()->{day=0;go(6);});add(body,b,M,W);
    }
    void daily(LinearLayout parent,int active){
        HorizontalScrollView h=new HorizontalScrollView(this);h.setHorizontalScrollBarEnabled(false);
        int step=Math.max(48,(wide-32)/6);Chart chart=new Chart(this,w,t,0,15,false,active);
        chart.listener=k->{day=k;go(6);};
        h.addView(chart,dp(step*chart.count),dp(190));add(parent,h,M,190);
        if(active>=5)h.post(()->h.scrollTo(dp((active-2)*step),0));
    }
    void hourly(LinearLayout parent,int index){
        int start=0;
        long time=index<0?System.currentTimeMillis()-3599000L:w.days.get(index).time;
        while(start<w.hours.size()&&w.hours.get(start).time<time)start++;
        if(start>=w.hours.size()){add(parent,tx("暂无分时预报",14,sub,false),M,45);return;}
        HorizontalScrollView hsv=new HorizontalScrollView(this);hsv.setHorizontalScrollBarEnabled(false);
        hsv.setBackground(round(panel,13));
        Chart ch=new Chart(this,w,t,start,24,true,0);
        hsv.addView(ch,dp(Math.max(54,(wide-32)/6)*ch.count),dp(167));add(parent,hsv,M,167);
    }
    @Override protected void onStop(){if(cities!=null)cities.stop();super.onStop();}
    private String amount(int i,String unit){return i<0?"—":i+unit;}
    private void grid(LinearLayout parent,String[][] pairs){
        LinearLayout b=group(parent);
        for(int i=0;i<pairs.length;i+=3){
            if(i!=0)rule(b);LinearLayout row=box(H);pad(row,0,14,0,14);
            for(int j=i;j<i+3&&j<pairs.length;j++){
                LinearLayout cell=box(V);cell.setGravity(C);
                add(cell,center(pairs[j][0],12,sub,false),M,W);gap(cell,5);
                TextView val=single(center(pairs[j][1],15,ink,true));val.setAutoSizeTextTypeUniformWithConfiguration(10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                add(cell,val,M,23);grow(row,cell);
            }
            add(b,row,M,W);
        }
    }
    private void metrics(LinearLayout parent){
        Weather.Day d=w.days.get(0);
        grid(parent,new String[][]{
            {"体感温度",w.feels+"°C"},{"相对湿度",pc(w.humidity)},{"紫外线",uv(w.uv)},
            {wind(w.direction).isEmpty()?"风速":wind(w.direction),amount(w.wind," km/h")},{"能见度",amount(w.visibility," km")},{"气压",amount(w.pressure," hPa")},
            {"日出",fmt(w,d.sunrise,"HH:mm")},{"日落",fmt(w,d.sunset,"HH:mm")},{"降水概率",pc(d.rain)}
        });
        if(w.aqi>=0){
            section(parent,"空气质量","CAMS 模型 · 美标");
            grid(parent,new String[][]{{"AQI",w.aqi+" "+aqi(w.aqi)},{"PM2.5",amount(w.pm25," μg/m³")},{"PM10",amount(w.pm10," μg/m³")}});
        }
    }
    private void dailyList(LinearLayout parent){
        LinearLayout list=group(parent);
        for(int i=0;i<w.days.size();i++){
            if(i!=0)rule(list);
            Weather.Day d=w.days.get(i);int k=i;
            LinearLayout row=box(H);pad(row,0,9,0,9);
            add(row,tx(fmt(w,d.time,"M/d"),14,sub,false),50,W);
            add(row,tx(fmt(w,d.time,"yyyyMMdd").equals(fmt(w,System.currentTimeMillis(),"yyyyMMdd"))?"今天":fmt(w,d.time,"E"),14,ink,i==0),40,W);
            add(row,picture(t,d.code,false,36),36,36);gap(row,6);
            grow(row,single(tx(desc(d.code),14,ink,false)));
            add(row,center(d.high+"°",15,ink,true),42,W);add(row,center(d.low+"°",15,sub,false),42,W);
            touch(row,0,10,()->{day=k;go(6);});add(list,row,M,W);
        }
    }
    private void detail(){
        Weather.Day d=w.days.get(day);
        LinearLayout hero=box(H);
        int sz=Math.min(163,(wide-40)/2);
        add(hero,picture(t,d.code,false,sz),sz,sz);gap(hero,12);
        LinearLayout info=box(V);add(info,tx(w.city.name,14,sub,false),M,W);gap(info,4);
        add(info,tx(desc(d.code),27,ink,false),M,W);add(info,tx(range(d),21,ink,false),M,W);
        grow(hero,info);add(body,hero,M,W);gap(body,7);
        grid(body,new String[][]{{"日出",fmt(w,d.sunrise,"HH:mm")},{"日落",fmt(w,d.sunset,"HH:mm")},{"降水概率",pc(d.rain)},{"最高风速",amount(d.wind," km/h")},{"紫外线",uv(d.uv)},{"昼长",d.sunset>d.sunrise&&d.sunrise>0?(d.sunset-d.sunrise)/3600000+"时"+((d.sunset-d.sunrise)/60000%60)+"分":"—"}});
        section(body,"分时天气","降水概率");hourly(body,day);section(body,"每日气温","左右滑动切换日期");daily(body,day);
        source(body);
    }
    private void travel(){
        LinearLayout header=box(H);pad(header,3,10,3,13);grow(header,tx(w.city.name,24,ink,true));
        add(header,button("切换城市",false,()->go(1)),W,W);add(body,header,M,W);
        add(body,tx("选择出行日期，查看逐时天气和日出日落。",14,sub,false),M,W);gap(body,14);
        dailyList(body);source(body);
    }
    private void source(LinearLayout panel){
        TextView credit=center("天气数据  Open-Meteo  ·  空气数据  CAMS",12,sub,false);
        pad(credit,0,18,0,7);add(panel,touch(credit,0,8,this::sources),M,W);
    }
    private void sources(){
        LinearLayout b=box(V);
        String s="天气预报由 Open-Meteo 提供，空气质量使用 CAMS 全球模型估算，按美国 AQI 标度展示。数值经过四舍五入，日降水概率取当日最高值。预报和附近站点实测会有差异。\n\n中国气象局预警经世界气象组织 SWIC 转发。应用下载预警索引，在本机匹配行政区，再请求相关预警原文。请求不含经纬度，所请求的预警可能反映关注地区。\n\n在线地名由 Open-Meteo 和 GeoNames 提供。开启跟随后，「天气」按你允许的精度定位，坐标取两位小数后用于查询地名、保存地点和获取天气。允许后台定位后，定时更新也会先定位，再查询当地天气。手动选城即停止跟随。";
        TextView text=tx(s,14,ink,false);text.setLineSpacing(dp(4),1);add(b,text,M,W);gap(b,12);
        String[][] links={{"气象预警 · SWIC","https://severeweather.wmo.int/note.html"},{"天气与气象模型","https://open-meteo.com/"},{"空气质量 · CAMS","https://atmosphere.copernicus.eu/"},{"地名 · GeoNames","https://www.geonames.org/"},{"预报数据许可 · CC BY 4.0","https://creativecommons.org/licenses/by/4.0/"}};
        for(String[] pair:links){
            option(b,pair[0],"",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(pair[1])));}catch(Exception e){toast("没有可用的浏览器");}});
            rule(b);
        }
        try (java.io.InputStream input=getAssets().open("NOTICE-cities.txt");java.util.Scanner reader=new java.util.Scanner(input,"UTF-8")){
            String notice=reader.useDelimiter("\\A").next();gap(b,16);add(b,tx(notice,12,sub,false),M,W);
        }catch(Exception ignored){}
        sheet("数据来源与隐私",b);
    }
    private void more(){
        LinearLayout art=box(H);art.setGravity(C);pad(art,0,5,0,8);
        for(int code:new int[]{0,2,61,71})grow(art,picture(t,code,false,Math.min(82,(wide-56)/4)));
        add(body,art,M,W);
        LinearLayout g=group(body);
        option(g,"更换主题",NAMES[t],()->go(4));rule(g);option(g,"桌面小组件","9 种布局",()->go(5));
        section(body,"天气显示",null);g=group(body);
        boolean both=Store.p(this).getBoolean("two",true);
        Switch two=new Switch(this);two.setChecked(both);two.setText("今日、明日同屏");two.setTextSize(16);two.setTextColor(ink);pad(two,0,12,0,12);
        two.setOnCheckedChangeListener((v,on)->Store.p(this).edit().putBoolean("two",on).apply());add(g,two,M,W);
        rule(g);option(g,"城市管理",Store.cities(this).size()+" 个城市",()->go(1));
        boolean follow=Store.following(this);
        rule(g);option(g,"跟随当前位置",follow?"已开启":"未开启",()->{
            if(!follow){cities.locate();return;}
            cities.cancelLocation();
            Store.choose(this,Store.selected(this));
            render(true);toast("已固定当前地点");
        });
        if(follow){
            rule(g);
            boolean precise=LocationFix.precise(this);
            option(g,"定位精度",precise?"精确位置":LocationFix.allowed(this,false)?"大致位置":"未授权",
                precise?cities::appSettings:()->cities.requestAccuracy(44));
            rule(g);
            boolean allowed=LocationFix.allowed(this,true);
            option(g,"后台定位",allowed?"已允许":"去授权",allowed?cities::appSettings:cities::backgroundSettings);
        }
        if(city!=null){
            String id=Store.key(city);
            long success=Store.p(this).getLong("lastBg"+id,0);
            long fail=Store.p(this).getLong("lastFail"+id,0);
            String when=success<=0?"等待首次更新":android.text.format.DateFormat.format("M月d日 HH:mm",success).toString();
            section(body,"后台更新",city.name);g=group(body);
            option(g,"上次成功取数",when,null);
            int reason=Store.p(this).getInt("bgReason"+id,0);
            if(success>0 && reason>0){
                rule(g);
                option(g,"更新方式",reason==1?"系统定时任务":reason==2?"应用升级后补刷":"小组件或开机补刷",null);
            }
            rule(g);
            option(g,"应用信息","自启动与省电策略",cities::appSettings);
            String explain=follow&&!LocationFix.allowed(this,true)?"允许后台定位后，定时更新会先定位再查天气。":
                follow&&Store.p(this).getBoolean("bgLocationMissed",false)?"上次后台定位失败，已保留原预报，稍后重试。":
                !Store.p(this).getBoolean("scheduleOk",true)?"系统暂未接受更新任务。":
                fail>success?"上一次后台请求失败，已保留缓存，将自动重试。":"约每 15 分钟尝试更新，省电模式或网络不佳时可能延迟。";
            TextView info=tx(explain,13,sub,false);pad(info,0,1,0,14);add(g,info,M,W);
        }
        section(body,"天气通知",null);g=group(body);
        warnings.settings(g);rule(g);
        Switch digest=new Switch(this);
        digest.setText("早晚天气预报");digest.setTextSize(16);digest.setTextColor(ink);pad(digest,0,12,0,12);
        digest.setChecked(Store.p(this).getBoolean("digest",false)&&getSystemService(NotificationManager.class).areNotificationsEnabled());
        digest.setOnCheckedChangeListener((v,on)->{
            if(on&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},42);return;
            }
            if(on&&!getSystemService(NotificationManager.class).areNotificationsEnabled()){toast("请先在系统设置中开启通知");v.setChecked(false);return;}
            Store.p(this).edit().putBoolean("digest",on).apply();Store.schedule(this);
        });
        add(g,digest,M,W);
        TextView note=tx("按所选城市的当地时间，早上推送今天、晚上推送明天的天气。系统省电可能延迟更新。",13,sub,false);
        note.setLineSpacing(dp(3),1);pad(note,0,0,0,13);add(g,note,M,W);
        gap(body,21);g=group(body);option(g,"数据来源与隐私",null,this::sources);
        rule(g);option(g,"更新天气",w==null?"":stale(w),()->{if(city==null)cities.search();else{go(0);sync(true);}});
        gap(body,24);add(body,center("天气   1.4.0",13,sub,false),M,W);
    }
}
