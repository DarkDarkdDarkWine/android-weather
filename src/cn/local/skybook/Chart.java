package cn.local.skybook;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;
import java.util.List;

final class Chart extends View {
    final Weather w;
    final int t,offset,count,index;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    final boolean hourly;
    int min=999,max=-999;
    private float s;
    private float[] high,low;
    private Bitmap[] icons;
    private int width0;
    private int ink,muted;
    interface Tap {void onDay(int i);}
    Tap listener;
    Chart(Context c, Weather w,int t,int offset,int n,boolean hourly,int index){
        super(c);this.w=w;this.t=t;this.offset=offset;this.hourly=hourly;this.index=index;
        count=Math.max(0,Math.min(n,(hourly?w.hours.size():w.days.size())-offset));
        ink=Look.ink(t);muted=Look.sub(t);
        high=new float[count];low=new float[count];icons=new Bitmap[count];
        p.setTextAlign(Paint.Align.CENTER);
        for(int j=0;j<count;j++){
            int i=offset+j;
            if(hourly)high[j]=low[j]=w.hours.get(i).temp;
            else{Weather.Day d=w.days.get(i);high[j]=d.high;low[j]=d.low;}
            min=Math.min(min,(int)low[j]);max=Math.max(max,(int)high[j]);
        }
        setClickable(true);setContentDescription(hourly?"逐小时天气，左右滑动查看":"多日气温趋势，点按查看分时预报");
    }
    // HorizontalScrollView may offer UNSPECIFIED to its scrolling child,
    // even with a fixed LayoutParams.width. Keep the complete 15/24 column extent.
    @Override protected void onMeasure(int wm,int hm){
        ViewGroup.LayoutParams lp=getLayoutParams();
        int width=lp!=null && lp.width>0?lp.width:Math.round(count*55*getResources().getDisplayMetrics().density);
        int height=lp!=null && lp.height>0?lp.height:Math.round((hourly?175:192)*getResources().getDisplayMetrics().density);
        setMeasuredDimension(width,resolveSize(height,hm));
    }
    private void text(Canvas c,String label,float x,float y,float size,int cl,boolean bold){
        p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(cl);p.setTextSize(size*s);
        p.setTypeface(Typeface.create(t==3?"monospace":"sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        c.drawText(label,x,y*s,p);
    }
    private float y(float val){
        return (hourly?155:176)*s-((val-min)*s*(hourly?37:40)/Math.max(5,max-min));
    }
    private void curve(Canvas c,float[] arr,int col,boolean fill){
        Path path=new Path();float dx=getWidth()/(float)count;
        path.moveTo(0,y(arr[0]));path.lineTo(dx*.5f,y(arr[0]));
        for(int i=1;i<count;i++)path.cubicTo(i*dx,y(arr[i-1]),i*dx,y(arr[i]),(i+.5f)*dx,y(arr[i]));
        path.lineTo(getWidth(),y(arr[count-1]));
        if(fill){
            Path bg=new Path(path);bg.lineTo(getWidth(),getHeight());bg.lineTo(0,getHeight());bg.close();
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0,110*s,0,getHeight(),Look.alpha(col,67),Look.alpha(col,3),Shader.TileMode.CLAMP));
            c.drawPath(bg,p);p.setShader(null);
        }
        p.setColor(Look.alpha(col,175));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*1.25f);c.drawPath(path,p);
        p.setStyle(Paint.Style.FILL);
        for(int i=0;i<count;i++){
            p.setColor(col);c.drawCircle((i+.5f)*dx,y(arr[i]),s*2.6f,p);
            p.setColor(Look.panel(t));c.drawCircle((i+.5f)*dx,y(arr[i]),s*1.4f,p);
        }
    }
    @Override protected void onDraw(Canvas c){
        if(count==0)return;
        float dx=getWidth()/(float)count;
        s=Math.min(getHeight()/(hourly?175f:192f),dx/46f);
        if(s<=0)return;
        if(width0!=getWidth()){width0=getWidth();Arrays.fill(icons,null);}
        for(int i=0;i<count;i++){
            int k=offset+i;float x=dx*(i+.5f);
            int code;boolean night=false;String heading,headline;
            if(hourly){
                Weather.Hour h=w.hours.get(k);code=h.code;night=h.night;
                heading=Look.fmt(w,h.time,"HH:mm");headline=Look.pc(h.rain);
            }else{
                Weather.Day d=w.days.get(k);code=d.code;
                boolean current=Look.fmt(w,w.days.get(0).time,"yyyyMMdd").equals(Look.fmt(w,System.currentTimeMillis(),"yyyyMMdd"));
                heading=current&&k==0?"今天":current&&k==1?"明天":Look.fmt(w,d.time,"E");
                headline=Look.fmt(w,d.time,"M.d");
                if(k==index){
                    p.setStyle(Paint.Style.FILL);p.setColor(Look.alpha(Look.accent(t),17));
                    c.drawRoundRect(x-dx*.47f,1*s,x+dx*.47f,getHeight()-s,9*s,9*s,p);
                }
            }
            boolean emph=hourly?i==0:k==index;
            text(c,heading,x,22,12,emph?Look.accent(t):ink,emph);
            if(!hourly)text(c,headline,x,39,10.5f,muted,false);
            int side=Math.round((hourly?33:32)*s);
            if(icons[i]==null)icons[i]=Art.icon(t,code,night,Math.max(1,side));
            c.drawBitmap(icons[i],x-side*.5f,(hourly?30:46)*s,null);
            text(c,(int)high[i]+"°",x,hourly?81:96,14,ink,emph);
            text(c,hourly?headline:(int)low[i]+"°",x,hourly?101:116,12,muted,false);
        }
        int line=t==4?0xfff1f9ff:t==1?0xff86b3df:0xff80bad6;
        curve(c,high,line,true);
        if(!hourly)curve(c,low,t==4?0xffd3e1fc:0xff9aaeca,false);
    }
    private int tapped;
    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.getAction()==MotionEvent.ACTION_DOWN){tapped=(int)(e.getX()*count/getWidth());return true;}
        if(e.getAction()==MotionEvent.ACTION_UP)performClick();
        return true;
    }
    @Override public boolean performClick(){
        super.performClick();if(listener!=null && tapped>=0 && tapped<count)listener.onDay(offset+tapped);return true;
    }
}
