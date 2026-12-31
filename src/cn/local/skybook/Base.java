package cn.local.skybook;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.util.*;
import static cn.local.skybook.Look.*;

abstract class Base extends Activity {
    static final int W=-2,M=-1,H=0,V=1,C=Gravity.CENTER;
    int t,bg,ink,sub,ac,panel,soft,line,wide;
    int dp(float f){return Math.round(f*getResources().getDisplayMetrics().density);}
    int screen(){return Math.round(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density);}
    void palette(){
        t=Store.theme(this);bg=bg(t);ink=ink(t);sub=sub(t);ac=accent(t);panel=panel(t);
        soft=alpha(ac,26);line=alpha(ink,30);wide=Math.min(580,screen());
        Window win=getWindow();win.setStatusBarColor(bg);win.setNavigationBarColor(bg);
        win.setBackgroundDrawable(new ColorDrawable(bg));
        win.getDecorView().setSystemUiVisibility(t==1||t==4?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    LinearLayout box(int o){
        LinearLayout b=new LinearLayout(this);b.setOrientation(o);b.setBaselineAligned(false);
        if(o==H)b.setGravity(Gravity.CENTER_VERTICAL);return b;
    }
    void pad(View v,int l,int u,int r,int d){v.setPadding(dp(l),dp(u),dp(r),dp(d));}
    <T extends View>T add(LinearLayout parent,T v,int w,int h){
        parent.addView(v,new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h)));return v;
    }
    <T extends View>T grow(LinearLayout b,T v){return grow(b,v,1f);}
    <T extends View>T grow(LinearLayout b,T v,float weight){
        b.addView(v,b.getOrientation()==H?new LinearLayout.LayoutParams(0,W,weight):new LinearLayout.LayoutParams(M,0,weight));return v;
    }
    void gap(LinearLayout b,int n){add(b,new Space(this),n,n);}
    void rule(LinearLayout b){View v=new View(this);v.setBackgroundColor(line);b.addView(v,new LinearLayout.LayoutParams(M,Math.max(1,dp(.55f))));}
    TextView tx(String s,float size,int fg,boolean bold){
        TextView v=new TextView(this);
        v.setText(s);v.setTextSize(size);v.setTextColor(fg);v.setGravity(Gravity.CENTER_VERTICAL);
        v.setIncludeFontPadding(false);
        v.setTypeface(Typeface.create(t==3?"monospace":t==2?"serif":bold?"sans-serif-medium":"sans-serif",bold?1:0));
        return v;
    }
    TextView center(String s,float size,int fg,boolean bold){TextView v=tx(s,size,fg,bold);v.setGravity(C);return v;}
    TextView single(TextView x){x.setSingleLine(true);x.setEllipsize(TextUtils.TruncateAt.END);return x;}
    Drawable round(int color,int r){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(t==3?2:r));return g;
    }
    <T extends View>T touch(T v,int color,int r,Runnable action){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(ac,49)),round(color,r),round(0xffffffff,r)));
        v.setOnClickListener(x->action.run());return v;
    }
    TextView button(String s,boolean solid,Runnable action){
        TextView v=center(s,15,solid?(t==1||t==4?0xff222630:0xffffffff):ac,true);
        pad(v,14,10,14,10);v.setMinHeight(dp(44));return touch(v,solid?ac:soft,14,action);
    }
    TextView stamp(String s,int fill,int text){
        TextView v=center(s,12,text,false);pad(v,7,3,7,3);v.setBackground(round(fill,5));return v;
    }
    ImageView picture(int style,int code,boolean night,int size){
        ImageView v=new ImageView(this);v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageBitmap(Art.icon(style,code,night,dp(size)));v.setContentDescription(desc(code));return v;
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    LinearLayout section(LinearLayout b,String title,String right){
        LinearLayout head=box(H);pad(head,1,20,1,11);grow(head,tx(title,16,ink,true));
        if(right!=null)add(head,tx(right,12,sub,false),W,W);
        add(b,head,M,W);return head;
    }
    LinearLayout group(LinearLayout b){
        LinearLayout v=box(V);v.setBackground(round(panel,15));pad(v,15,2,15,2);return add(b,v,M,W);
    }
    LinearLayout option(LinearLayout p,String name,String value,Runnable task){
        LinearLayout row=box(H);pad(row,1,15,1,15);
        grow(row,tx(name,16,ink,false));if(value!=null)add(row,tx(value,13,sub,false),W,W);
        if(task!=null){gap(row,8);add(row,tx("›",20,sub,false),W,W);touch(row,0,9,task);}
        return add(p,row,M,W);
    }
    Dialog sheet(String title,LinearLayout body){
        Dialog d=new Dialog(this);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout wrap=box(V);pad(wrap,18,16,18,20);wrap.setBackground(round(bg,22));
        LinearLayout bar=box(H);grow(bar,single(tx(title,20,ink,true)));
        TextView x=center("×",23,sub,false);x.setContentDescription("关闭");
        add(bar,touch(x,soft,20,d::dismiss),38,38);add(wrap,bar,M,W);gap(wrap,12);
        add(wrap,body,M,W);
        ScrollView sv=new ScrollView(this);sv.addView(wrap);sv.setVerticalScrollBarEnabled(false);d.setContentView(sv);
        Window win=d.getWindow();win.setBackgroundDrawable(new ColorDrawable(0));win.setDimAmount(.4f);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setCanceledOnTouchOutside(true);d.show();win.setLayout(dp(Math.min(wide-24,500)),W);return d;
    }
    TextView mini(String s,float size,String description,Runnable action){
        TextView v=center(s,size,ac,false);v.setContentDescription(description);return touch(v,0,24,action);
    }
    void segments(LinearLayout b,String[] options,int selection,java.util.function.IntConsumer select){
        LinearLayout r=box(H);r.setBackground(round(soft,12));pad(r,3,3,3,3);
        for(int i=0;i<options.length;i++){
            int k=i;boolean on=i==selection;
            TextView v=center(options[i],14,on?ink:sub,on);v.setMinHeight(dp(36));
            grow(r,touch(v,on?panel:0,10,()->select.accept(k)));
        }
        add(b,r,M,W);
    }
    // Native line symbols match the navigation and use the current palette.
    View symbol(int kind,boolean active){
        return new View(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas c){
                float scale=Math.min(dp(26),Math.min(getWidth(),getHeight()))/26f;
                c.translate((getWidth()-26*scale)/2,(getHeight()-26*scale)/2);c.scale(scale,scale);
                p.setStrokeWidth(active?1.9f:1.45f);p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeCap(Paint.Cap.ROUND);p.setColor(active?ac:sub);
                Path path=new Path();
                if(kind==0){
                    c.drawCircle(13,13,6,p);
                    for(int i=0;i<8;i++){c.drawLine(13,2,13,4,p);c.rotate(45,13,13);}
                }else if(kind==1){
                    for(int i=0;i<3;i++){
                        c.drawCircle(4,6+i*7,1,p);c.drawLine(9,6+i*7,22,6+i*7,p);
                    }
                }else if(kind==2){
                    c.drawRoundRect(3,7,23,22,3,3,p);c.drawLine(7,8,7,21,p);c.drawLine(19,8,19,21,p);
                    path.moveTo(9,7);path.lineTo(9,4);path.lineTo(17,4);path.lineTo(17,7);c.drawPath(path,p);
                }else if(kind==3){
                    for(int i=0;i<3;i++)c.drawCircle(5+i*8,13,1.8f,p);
                }else if(kind==4){
                    path.moveTo(3,12);path.lineTo(23,3);path.lineTo(15,23);path.lineTo(12,15);path.close();c.drawPath(path,p);c.drawLine(12,15,23,3,p);
                }else if(kind==5){
                    c.drawLine(13,3,13,23,p);c.drawLine(3,13,23,13,p);
                }else{
                    c.drawArc(4,4,22,22,-50,285,false,p);path.moveTo(3,15);path.lineTo(5,20);path.lineTo(10,18);c.drawPath(path,p);
                }
            }
        };
    }
}
