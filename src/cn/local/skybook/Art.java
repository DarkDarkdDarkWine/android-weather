package cn.local.skybook;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** Original weather plates, drawn in a 200-unit square. No assets or screen density assumptions. */
public final class Art {
    private Art() {}

    public static Bitmap icon(int theme, int code, boolean night, int px) {
        int side = Math.max(1, px);
        Bitmap image = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        draw(new Canvas(image), theme, code, night, side * .5f, side * .5f, side);
        return image;
    }

    public static void draw(Canvas c, int theme, int code, boolean night, float x, float y, float size) {
        if (c == null || !(size > 0) || !Float.isFinite(size)) return;
        int saved = c.save();
        try {
            c.translate(x - size * .5f, y - size * .5f);
            c.scale(size / 200f, size / 200f);
            c.clipRect(0, 0, 200, 200);
            if (code < 0 || code > 99 || "暂无".equals(Look.desc(code))) {
                Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
                dash.setColor(theme == 1 || theme == 4 ? 0x99ffffff : 0x995c666e);
                dash.setStrokeWidth(7f);
                dash.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(69, 100, 131, 100, dash);
            } else new Plate(c, theme, code, night, size).render();
        } finally {
            c.restoreToCount(saved);
        }
    }

    private static final class Plate {
        final Canvas c;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int t, w;
        final boolean night, small, fine, sun, part, mist, rain, snow, storm, wet;
        static final int WHITE = 0xffffffff, NAVY = 0xff264967, INK = 0xff394f4e;
        static final float RAD = (float) (Math.PI / 180);

        Plate(Canvas canvas, int theme, int code, boolean dark, float size) {
            c = canvas;
            t = theme < 0 || theme > 7 ? 0 : theme;
            w = code;
            night = dark;
            small = size < 80;
            fine = size >= 145;
            part = w == 1 || w == 2;
            mist = w == 45 || w == 48;
            storm = w >= 95 && w <= 99;
            snow = (w >= 71 && w <= 77) || w == 85 || w == 86;
            rain = (w >= 51 && w <= 67) || (w >= 80 && w <= 82);
            wet = storm || snow || rain;
            sun = !wet && !part && !mist && w != 3;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        void ink(int color, float width) {
            p.setShader(null);
            p.setColor(color);
            p.setStyle(width == 0 ? Paint.Style.FILL : Paint.Style.STROKE);
            if (width > 0) p.setStrokeWidth(width);
        }
        void wash(float y0, float y1, int top, int bottom) {
            ink(WHITE, 0);
            p.setShader(new LinearGradient(0, y0, 0, y1, top, bottom, Shader.TileMode.CLAMP));
        }
        void soft(float x, float y, float r, int inner, int outer) {
            ink(WHITE, 0);
            p.setShader(new RadialGradient(x, y, r, inner, outer, Shader.TileMode.CLAMP));
        }
        void dot(float x, float y, float r, int color) {
            ink(color, 0); c.drawCircle(x, y, r, p);
        }
        void oval(float x, float y, float a, float b, int color) {
            ink(color, 0); c.drawOval(x-a,y-b,x+a,y+b,p);
        }
        void line(float x, float y, float xx, float yy, int color, float thickness) {
            ink(color, thickness); c.drawLine(x,y,xx,yy,p);
        }
        void fill(Path path, int color) { ink(color,0); c.drawPath(path,p); }
        void edge(Path path, int color, float width) { ink(color,width); c.drawPath(path,p); }
        Path shape(float... xy) {
            Path z = new Path(); z.moveTo(xy[0],xy[1]);
            for (int k=2;k<xy.length;k+=2) z.lineTo(xy[k],xy[k+1]);
            z.close(); return z;
        }
        void poly(int color,float... xy) { fill(shape(xy),color); }
        void bend(float x,float y,float a,float b,float xx,float yy,int col,float width) {
            Path q = new Path(); q.moveTo(x,y); q.quadTo(a,b,xx,yy); edge(q,col,width);
        }
        void place(float x,float y,float scale) { c.save(); c.translate(x,y); c.scale(scale,scale); }
        void star(float x,float y,float r,int col) {
            poly(col,x,y-r, x+r*.22f,y-r*.21f, x+r*.8f,y, x+r*.22f,y+r*.2f,
                    x,y+r, x-r*.23f,y+r*.2f, x-r*.8f,y, x-r*.22f,y-r*.21f);
        }
        void face(float x,float y,float scale,boolean wink) {
            place(x,y,scale);
            int col = t == 4 ? NAVY : 0xff613e30;
            oval(-18,-4,3.2f,5.6f,col);
            if (wink) bend(12,-3,18,-12,24,-3,col,3.3f);
            else oval(18,-4,3.2f,5.6f,col);
            bend(-8,4,0,15,8,4,col,3.5f);
            if (!small) {
                oval(-27,5,7,4,0xa6ff8062); oval(27,5,7,4,0xa6ff8062);
                dot(-18.7f,-6,1.1f,WHITE);
                if (!wink) dot(17.3f,-6,1.1f,WHITE);
            }
            c.restore();
        }
        void rays(float r1,float r2,int count,int color,float width,boolean dotted) {
            for (int i=0;i<count;i++) {
                float a=360f*i/count*RAD, x=(float)Math.cos(a), y=(float)Math.sin(a);
                float r = (i%2==0 ? r2 : r2-(r2-r1)*.29f);
                line(x*r1,y*r1,x*r,y*r,color,width);
                if (dotted && fine && i%2==0) {
                    line(x*(r+3),y*(r+3),x*(r+5),y*(r+5),color,width*.86f);
                    dot(x*(r+8),y*(r+8),width*.52f,color);
                }
            }
        }
        // Sun or moon in a circle of radius 94, scaled for the foreground cloud.
        void sky(float x,float y,float scale,boolean expression) {
            place(x,y,scale);
            boolean vivid=t==4, playful=t==7;
            boolean outline=vivid||playful;
            int rim=vivid?NAVY:0xff875333;
            if (night) {
                if (t==1) {
                    soft(0,0,95,0x66fbdf9b,0x00feddb4); c.drawCircle(0,0,95,p);
                }
                Path m=new Path();
                m.moveTo(11,-71); m.cubicTo(-60,-82,-94,0,-49,50);
                m.cubicTo(-11,92,59,70,72,15);
                m.cubicTo(8,39,-31,-24,11,-71); m.close();
                wash(-73,69,t==0?0xffffdf8a:0xffffe57c,t==1?0xfffff3c8:0xffffc85f);
                c.drawPath(m,p);
                if (outline) edge(m,rim,small?6:3.6f);
                int st=t==1||vivid?0xfffff5c3:0xffd7a046;
                star(44,-45,small?17:13,st);
                star(72,-13,small?8:6,st);
                if (!small) { dot(34,-12,2.5f,st); dot(68,-64,2,st); star(-64,65,5,st); }
                if (expression && outline) {
                    bend(-54,3,-47,11,-40,3,rim,3.5f);
                    oval(-50,16,7,3.5f,0xffff976a);
                }
            } else if (t==0) {
                rays(68,small?91:86,small?14:28,0xffeabe53,small?4.6f:1.35f,true);
                soft(-18,-32,108,0xffffeb9f,0xffffd66a);
                c.drawCircle(0,0,small?60:62,p);
                if (fine) {
                    ink(0x61fff5cf,1.35f); c.drawArc(-59,-59,59,59,212,74,false,p);
                }
            } else if (t==1) {
                soft(0,0,97,0xd8ffbb50,0x00ffb347); c.drawCircle(0,0,97,p);
                if (!small) rays(67,79,16,0x9bffe49b,2,false);
                soft(-15,-32,95,0xfffff7b8,0xffffab38); c.drawCircle(0,0,61,p);
                ink(0x89fff1b0,1.9f); c.drawCircle(0,0,60,p);
            } else if (t==6) {
                dot(-3,3,63,0x42efbb54); dot(3,-1,62,0x41ffd963);
                rays(70,87,16,0xffdfac48,small?4:2.1f,false);
                wash(-59,62,0xffffde79,0xfff4ad4b); c.drawCircle(0,0,60,p);
                if (fine) for(int i=0;i<38;i++) {
                    float a=i*2.4f, r=9+i*1.24f;
                    dot((float)Math.cos(a)*r,(float)Math.sin(a)*r,1+i%4,0x15fffbe2);
                }
            } else {
                if (playful) {
                    for(int i=0;i<13;i++) {
                        c.save(); c.rotate(i*360f/13); c.translate(0,-74);
                        oval(0,0,7,14,0xffef8b42); c.restore();
                    }
                } else {
                    rays(70,88,12,rim,small?8:5.5f,false);
                }
                dot(0,0,58,playful?0xffffba41:0xffffdc50);
                if (vivid) { ink(rim,small?6:4); c.drawCircle(0,0,58,p); }
                if (expression) face(0,1,1.23f,vivid);
                if (!small) {
                    ink(0xadffffff,4); c.drawArc(-46,-46,46,46,209,36,false,p);
                    dot(-10,-45,2.5f,0xabffffff);
                }
            }
            c.restore();
        }
        Path cloud() {
            Path z=new Path(); z.moveTo(-51,34);
            z.cubicTo(-90,33,-94,-18,-58,-22);
            z.cubicTo(-51,-46,-27,-49,-14,-40);
            z.cubicTo(9,-65,50,-47,51,-16);
            z.cubicTo(91,-15,91,34,54,34);
            z.cubicTo(30,37,-30,35,-51,34); z.close(); return z;
        }
        void cloudAt(float x,float y,float k,boolean expression) {
            place(x,y,k);
            Path body=cloud();
            int stroke=t==4?NAVY:0xff715644;
            if (t==0) {
                wash(-46,38,storm?0xff9bb1c0:0xffd6e4eb,storm?0xff6f8499:0xffa7bfce);
                c.drawPath(body,p);
                if (!small) {
                    Path rim=new Path(); rim.moveTo(-50,-20); rim.cubicTo(-44,-39,-25,-39,-16,-33);
                    rim.moveTo(-25,-19); rim.cubicTo(-15,-54,34,-54,43,-18);
                    edge(rim,0x89ffffff,1.8f);
                    if(fine) for(int i=0;i<5;i++) line(33+i*6,23,38+i*6,17,0x65eff7f9,1.2f);
                }
            } else if (t==1) {
                wash(-36,37,0xfffdfdff,storm?0xff8492af:0xffc2d2eb);
                c.drawPath(body,p);
                c.save(); c.clipPath(body);
                float[] a={-51,7,29,-32,-14,30,12,-10,41,55,10,27,-11,24,29};
                for(int i=0;i<a.length;i+=3) {
                    float cx=a[i],cy=a[i+1],r=a[i+2];
                    soft(cx-r*.34f,cy-r*.55f,1.52f*r,0xffffffff,0x0cb9caeb);
                    c.drawCircle(cx,cy,r,p);
                }
                c.restore();
                ink(0x60ffffff,1.1f); c.drawPath(body,p);
            } else if(t==6) {
                wash(-45,37,0xffb4d8df,0xff76aebf); c.drawPath(body,p);
                c.save(); c.translate(-3,-3); fill(body,0x53d9eeed); c.restore();
                if(fine) {
                    oval(-32,-11,26,22,0x46edf7ed); oval(14,-18,33,29,0x4ad7ebed);
                    oval(49,7,22,20,0x46e2f5f8);
                }
            } else {
                fill(body,storm?0xffc3d1e3:t==7?0xffddedf5:WHITE);
                c.save(); c.clipPath(body);
                Path sh=new Path(); sh.moveTo(-85,4); sh.cubicTo(-51,37,30,9,84,16);
                sh.lineTo(85,44); sh.lineTo(-85,44); sh.close();
                fill(sh,t==7?0xffb6d9e7:0xffd3eaf7); c.restore();
                edge(body,stroke,t==7?3.0f:small?6:4.0f);
                if(expression) face(0,-3,1.05f,false);
            }
            c.restore();
        }
        void drop(float x,float y,float r,int color,boolean shine) {
            place(x,y,r);
            Path d=new Path(); d.moveTo(0,-1.6f);
            d.cubicTo(-.2f,-1.12f,-.9f,-.39f,-.9f,.22f);
            d.cubicTo(-.9f,1.43f,.9f,1.43f,.9f,.22f);
            d.cubicTo(.9f,-.36f,.22f,-1.18f,0,-1.6f); d.close();
            fill(d,color);
            if(shine&&!small) {
                dot(-.34f,.05f,.19f,0xcbffffff);
                bend(-.38f,.45f,-.28f,.61f,-.1f,.63f,0xa3ffffff,.12f);
            }
            if(t==4)edge(d,NAVY,.32f);
            c.restore();
        }
        void flake(float x,float y,float r,int color) {
            place(x,y,r);
            for(int i=0;i<6;i++) {
                line(0,0,0,-1,color,small?.23f:.15f);
                if(!small) {
                    line(0,-.56f,.24f,-.76f,color,.12f);
                    line(0,-.56f,-.24f,-.76f,color,.12f);
                }
                c.rotate(60);
            }
            c.restore();
        }
        void weather(float y) {
            int blue = t==1?0xff75c7ff:t==4?0xffc6f7ff:t==7?0xff61b3e9:t==6?0xff429f9b:0xff6f9fc1;
            if(mist) {
                int col=t==1?0xffb5c3db:t==4?WHITE:t==7?0xff8ab3c8:0xff9eb4ba;
                line(40,y,129,y,col,small?9:5);
                line(143,y,160,y,col,small?9:5);
                line(58,y+15,152,y+15,col,small?9:5);
                if(!small) line(70,y+28,127,y+28,col,4);
            } else if(storm) {
                Path bolt=shape(97,y-19,126,y-19,106,y+6,123,y+6,83,y+52,
                        95,y+18,78,y+18);
                fill(bolt,t==4?0xffffdf49:0xffffb731);
                if(t==4||t==7)edge(bolt,t==4?NAVY:0xffb66b2d,3);
                if(w==96||w==99) {
                    dot(59,y+8,6,blue); dot(143,y+22,6,blue);
                } else {
                    drop(60,y+8,8,blue,true); drop(143,y+16,8,blue,true);
                }
            } else if(snow) {
                int col=t==1||t==4?WHITE:t==6?0xff569999:0xff80aec8;
                flake(59,y+10,13,col); flake(100,y+24,16,col); flake(142,y+8,12,col);
                if(!small) {
                    dot(79,y+32,2,col); dot(119,y+4,2.8f,col); dot(135,y+33,3,col);
                    dot(49,y+35,2.4f,col); dot(89,y+1,1.8f,col);
                }
            } else if(rain) {
                boolean heavy=w==65||w==67||w==82;
                int count=small?3:heavy?5:3;
                for(int i=0;i<count;i++) {
                    float x=55+i*90f/(count-1), yy=y+(i%2==0?9:23);
                    float r=small?10:w<=55?6:8.4f;
                    if(t==5)poly(blue,x+6,yy-13,x+8,yy+4,x-2,yy+10,x-9,yy+2);
                    else drop(x,yy,r,blue,true);
                }
                if(w==56||w==57||w==66||w==67)flake(126,y+32,8,blue);
            }
        }
        void umbrella(boolean red) {
            int rainColor=red?0x714c6c76:small?0xff79adcb:0xbd8ebbd6;
            int ribs=red?0xff883631:0xff547790;
            int shank=red?0xff735344:0xff84929d;
            int n=small?6:14;
            for(int i=0;i<n;i++){
                float x=14+172f*(i+.16f)/n;
                float top=5+((i*17+4)%27), bottom=top+9+(i*7)%13;
                if(red)line(x+5,top,x-3,bottom,rainColor,small?3.6f:1.2f);
                else line(x,top,x,bottom,rainColor,small?3.9f:1.75f);
                if(!small && (x<41||x>156)) {
                    line(x,60+i%3*6,x-(red?9:0),83+i%3*6,rainColor,1.2f);
                }
            }
            if(!red) for(int i=0;i<(small?4:10);i++) {
                float x = i%2==0?14+7*i:184-7*i;
                float y = 113+(i*19)%43;
                line(x,y,x,y+9+i%5*3,rainColor,small?3.5f:1.6f);
                if(fine)dot(x,y+16+i%5*3,1.1f,rainColor);
            }
            c.save(); c.rotate(red?14:-7,100,100);
            line(100,25,100,166,shank,small?6:3.7f);
            if(!red) {
                Path j=new Path(); j.moveTo(100,144); j.lineTo(100,164);
                j.cubicTo(100,187,70,186,70,165);
                edge(j,shank,small?10:7.3f);
                if(fine) {
                    line(99,145,99,163,0xbbe1eaeb,1.3f);
                    line(96,145,104,145,0xff718393,2.1f);
                }
            } else line(100,146,100,178,0xff54362c,6);
            Path canopy=new Path(); canopy.moveTo(14,107);
            canopy.cubicTo(16,66,51,33,100,33);
            canopy.cubicTo(149,33,184,66,186,107);
            for(int i=4;i>0;i--) {
                float x=14+43*i;
                canopy.quadTo(x-21.5f,red?100:88,x-43,107);
            }
            canopy.close();
            wash(33,107,red?0xfff16946:0xffa8c7db,red?0xffb72c21:0xff6c95b1);
            c.drawPath(canopy,p);
            c.save(); c.clipPath(canopy);
            Path panel=new Path(); panel.moveTo(100,33); panel.quadTo(60,52,57,107);
            panel.lineTo(100,107);panel.close(); fill(panel,0x26ffffff);
            panel=new Path(); panel.moveTo(100,33);panel.quadTo(140,52,143,107);
            panel.lineTo(186,107); panel.lineTo(182,53); panel.close(); fill(panel,0x1a263c53);
            if(!small) {
                if(red) {
                    for(int i=-10;i<=10;i++) {
                        float a=i*8.7f*RAD;
                        line(100,33,100+135*(float)Math.sin(a),33+135*(float)Math.cos(a),
                             i%2==0?0x8affa979:0x67a12a20,1.2f);
                    }
                } else {
                    for(int j=0;j<12;j++) {
                        float x=12+j*15;
                        bend(100+(x-100)*.63f,32,x,60,x,111,0x6af5fcff,1.05f);
                        if(fine)bend(103+(x-100)*.63f,32,x+3,60,x+3,111,0x4784a3b7,.85f);
                    }
                    for(int i=0;i<8;i++) {
                        float y=39+9*i;
                        bend(10,y+8,100,y-10,190,y+8,0x7ce7f2f8,1.14f);
                        if(fine)bend(10,y+10,100,y-8,190,y+10,0x4c648799,.7f);
                    }
                }
                bend(12,94,100,83,188,94,red?0xffe9aa66:0xb3e0edf4,red?2:1.8f);
            }
            c.restore();
            edge(canopy,ribs,small?3.5f:1.5f);
            for(int i=-1;i<=1;i++) {
                bend(100,33,100+i*40,53,100+i*43,107,ribs,small?2.4f:1.35f);
            }
            if(!small) for(int i=0;i<5;i++) dot(14+i*43,107,1.7f,ribs);
            dot(100,32,red?4:3.4f,shank);
            c.restore();
            if(!red && !small && (w==56||w==57||w==66||w==67)) flake(145,151,15,ribs);
        }

        // Overlapping diluted ridges. Irregular dry-brush edges use deterministic offsets.
        void ridge(float start, float end, float base, float peak, float h, int top, int foot) {
            Path z=new Path();
            z.moveTo(start,base);
            int steps=small?12:64;
            for(int i=1;i<steps;i++) {
                float x=start+(end-start)*i/steps;
                float u=x<peak?(x-start)/(peak-start):(end-x)/(end-peak);
                float v=u*(.87f+.13f*(float)Math.cos(x*.15f));
                float y=base-h*v-(small?0:(i*13%7)*.8f);
                z.lineTo(x,y);
                if(fine&&u>.46f&&i%2==1) {
                    float dir=x<peak?-1:1;
                    line(x,y+1,x+dir*(5+i%5),y+9+i%9,0x37627777,1.1f);
                }
            }
            z.lineTo(end,base); z.close(); wash(base-h,base,top,foot); c.drawPath(z,p);
            if(snow) {
                c.save();c.clipPath(z);
                poly(0xdafafcf7,peak-38,base-h*1.36f,peak+38,base-h*1.36f,
                    peak+36,base-h*.51f,peak+10,base-h*.76f,peak+14,base-h*.62f,
                    peak-1,base-h*.79f,peak-8,base-h*.67f,peak-11,base-h*.71f,peak-33,base-h*.42f);
                c.restore();
            }
        }
        void scroll() {
            if(small&&rain) { umbrella(true); return; }
            if(small&&(snow||storm||mist)) {
                place(100,82,.87f); fill(cloud(),0xff6d8986); c.restore(); weather(124); return;
            }
            if(sun||part) {
                if(night) sky(119,65,small?.59f:.53f,false);
                else {
                    float r=small?37:32;
                    wash(29,95,0xffe66040,0xffefad78); c.drawCircle(119,64,r,p);
                    if(fine) {
                        line(89,78,121,78,0x8bf7f1e0,1.4f);
                        line(111,82,157,82,0x92f7f1e0,2.5f);
                    }
                }
            }
            if(w==3||part||mist||storm) {
                place(w==3?104:75,w==3?59:62,w==3?.7f:.46f);
                wash(-43,37,0xff778d8b,0x5fe5e5da); c.drawPath(cloud(),p); c.restore();
            }
            ridge(15,163,135,61,snow?93:61,0xa2819b9a,0x00becdc1);
            ridge(47,193,148,145,snow?102:69,0xb6628383,0x03c7d6c5);
            ridge(5,130,156,44,53,0xea3b6261,0x12648177);
            ridge(74,196,162,161,45,0xdf324f51,0x35618478);
            if(!small) {
                for(int i=0;i<11;i++) {
                    float y=151+i*2.6f,x=24+(i*31)%96;
                    line(x,y,x+15+(i*23)%50,y-.7f,0x57638685,.6f+i%3*.4f);
                }
                for(int i=0;i<6;i++) {
                    float x=137+i*7,y=150-i*1.5f,h=11+(i*13)%22;
                    line(x,y,x-1,y-h,INK,1.4f);
                    for(int b=1;b<6;b++) {
                        float dx=b*.92f, yy=y-h+h*b*.14f;
                        poly(0xd7315250,x-1,yy-3,x+dx,yy+3,x-1,yy+1,x-dx-1,yy+3);
                    }
                }
                if(!wet)for(int i=0;i<3;i++){
                    float x=36+i*15, y=50-i*6+i%2*9;
                    bend(x-7,y-4,x-2,y-4,x,y,INK,1.4f);
                    bend(x,y,x+3,y-5,x+6,y-5,INK,1.2f);
                }
                // Small vermilion seal with a negative-space mountain and river motif.
                ink(0xffb23b28,0); c.drawRoundRect(32,156,46,174,1.2f,1.2f,p);
                int seal=0xffffece0;
                line(35,160,35,165,seal,1);line(39,159,39,165,seal,1);
                line(43,160,43,165,seal,1);line(35,165,43,165,seal,1);
                bend(35,169,38,167,43,169,seal,1); line(37,171,43,171,seal,.8f);
            }
            if(rain) {
                place(95,108,.72f);c.translate(-100,-100);umbrella(true);c.restore();
            } else if(snow) {
                for(int i=0;i<(small?4:13);i++) {
                    float x=29+(i*31)%147, y=18+(i*19)%74;
                    dot(x,y,small?4:2,0xff9ebbbc);
                }
                flake(96,44,small?22:17,0xff527777);
            } else if(storm) {
                poly(0xffc4752e,91,57,118,57,99,83,116,83,80,131,91,94,78,94);
            } else if(mist) {
                for(int i=0;i<4;i++) {
                    float x=23+i%2*26, y=89+i*15;
                    bend(x,y,94,y-6,x+112,y,0xf2f9f5ea,6);
                }
            }
        }
        // A fixed grid for crisp two-tone handheld display art.
        boolean disk(int x,int y,int cx,int cy,int r) {
            return (x-cx)*(x-cx)+(y-cy)*(y-cy)<=r*r;
        }
        boolean pixelCloud(int x,int y,int level) {
            int v=y-level;
            return disk(x,v,8,0,5)||disk(x,v,15,-3,7)||disk(x,v,23,0,5)
                    ||(v>=0&&v<=5&&x>=8&&x<=23);
        }
        boolean pixelBody(int x,int y,int cx,int cy,int r) {
            if(!disk(x,y,cx,cy,r))return false;
            return !night || !disk(x,y,cx+r*2/3,cy-r/2,r-1);
        }
        void pixels() {
            int black=0xff222b28,paper=0xfff8f9e9,grey=0xffa8af9e;
            int cy=sun?16:10, cx=sun?16:20, r=sun?9:6, level=wet||mist?12:17;
            p.setAntiAlias(false);
            for(int y=0;y<32;y++)for(int x=0;x<32;x++){
                int col=0;
                if(sun||part) {
                    int a=Math.abs(x-cx),b=Math.abs(y-cy);
                    if(pixelBody(x,y,cx,cy,r)){
                        boolean rim=!pixelBody(x-1,y,cx,cy,r)||!pixelBody(x+1,y,cx,cy,r)
                                ||!pixelBody(x,y-1,cx,cy,r)||!pixelBody(x,y+1,cx,cy,r);
                        col=rim?black:(y-cy+x-cx>r*.54f&&(x+y)%2==0?grey:paper);
                    }else if(!night){
                        int d=Math.max(a,b);
                        if((Math.min(a,b)==0&&d>=r+3&&d<=r+6)
                                ||(a==b&&d>=r*.8f+1&&d<=r+2)
                                ||(sun&&(a*2==b||b*2==a)&&d==12))col=black;
                    }else if((Math.abs(x-cx-5)+Math.abs(y-cy+6)<=1)
                            ||(sun&&(Math.abs(x-27)+Math.abs(y-13)<=1||x==6&&y==24)))col=black;
                }
                if(!sun&&pixelCloud(x,y,level)) {
                    boolean rim=!pixelCloud(x-1,y,level)||!pixelCloud(x+1,y,level)
                            ||!pixelCloud(x,y-1,level)||!pixelCloud(x,y+1,level);
                    col=rim?black:y-level>2?(x+y)%2==0?black:grey:
                            ((x+y)%2==0&&(storm||y>level))?grey:paper;
                }
                if(rain&&y>19&&y<29&&(y<24||y>24)&&(x+y/2)%5==0&&x>4&&x<27)col=black;
                if(snow)for(int i=0;i<3;i++) {
                    int a=Math.abs(x-7-i*9), b=Math.abs(y-22-(i%2)*5);
                    if(a+b<=2&&(a*b==0||a==b))col=black;
                }
                if(mist&&y>=21&&y<=27&&y%3==0&&x>4+y%2*4&&x<24+y%2*4)col=black;
                if(storm&&y>=17&&y<=29) {
                    int a=x+(y-17)/2;
                    if(y<=23?a>=15&&a<=19:a>=18&&a<=21)col=black;
                    if(y==23&&x>=12&&x<=19)col=black;
                }
                if(col!=0) {
                    ink(col,0);
                    c.drawRect(x*6.25f,y*6.25f,(x+1)*6.25f,(y+1)*6.25f,p);
                }
            }
        }

        // Paper facets share vertices to give creases and alternating reflected light.
        void foldedSun(float x,float y,float s) {
            place(x,y,s);
            if(night) {
                poly(0xffc4c6cd,-73,-21,-39,-63,15,-74,-9,-21,-5,18,-43,39);
                poly(0xff8a9ab0,-73,-21,-5,18,70,24,32,64,-21,72,-62,39);
                poly(0xfff3d691,-73,-21,-39,-63,15,-74,-9,-21);
                poly(0xffefc478,-9,-21,18,15,70,24,-5,18);
                poly(0xff697e97,-5,18,32,64,70,24);
                poly(0xffacaec1,-62,39,-5,18,-21,72);
                star(48,-40,17,0xffcc923f);
            } else {
                for(int i=0;i<8;i++) {
                    c.save(); c.rotate(i*45f);
                    poly(i%2==0?0xfff5a441:0xffeda154,0,-94,-25,-51,23,-51);
                    poly(0xfff8c763,0,-94,0,-51,23,-51);
                    c.restore();
                }
                poly(0xffffdd7c,-22,-55,22,-55,55,-22,55,22,22,55,-22,55,-55,22,-55,-22);
                poly(0xffffedac,-55,-22,-22,-55,22,-55,-30,13);
                poly(0xffef9d45,-55,-22,-30,13,-22,55,-55,22);
                poly(0xfff4b74b,-30,13,55,-22,55,22,22,55,-22,55);
                poly(0xffe88b38,-30,13,55,22,22,55);
                poly(0xfffacc59,22,-55,55,-22,-30,13);
            }
            c.restore();
        }
        void folded() {
            if(sun) { foldedSun(100,100,1); return; }
            if(part)foldedSun(130,72,.69f);
            place(100,wet||mist?82:part?123:104,1);
            poly(0xffb6cad9,-85,8,-60,-21,-35,-21,-11,-49,28,-49,
                    51,-20,69,-16,86,8,65,35,-61,35);
            poly(0xffdde7e6,-85,8,-60,-21,-35,-21,-50,9);
            poly(0xff91afc5,-85,8,-50,9,-61,35);
            poly(0xff749cb9,-61,35,-50,9,4,4,-6,35);
            poly(0xff9fbace,-50,9,-11,-49,4,4);
            poly(0xffdee9ed,-11,-49,28,-49,4,4);
            poly(0xffb5cdda,28,-49,51,-20,4,4);
            poly(0xff85a6bf,4,4,51,-20,65,35);
            poly(0xff6085a5,-6,35,4,4,65,35);
            poly(0xffd9e3e5,51,-20,69,-16,86,8,40,8);
            poly(0xff9ab3c3,40,8,86,8,65,35);
            c.restore();
            weather(139);
        }
        // A leaf consists of two translucent washes meeting along a bent midrib.
        void leaf(float x,float y,float angle,float length,int color) {
            place(x,y,length/30); c.rotate(angle);
            Path a=new Path(); a.moveTo(0,0);a.cubicTo(-10,-6,-9,-20,2,-30);
            a.cubicTo(11,-18,10,-7,0,0);a.close();fill(a,color);
            Path b=new Path();b.moveTo(0,0);b.quadTo(-3,-16,2,-30);
            b.quadTo(15,-7,0,0);fill(b,0x36f5f4bd);
            if(fine) {
                bend(0,1,-2,-12,2,-27,0x72fffde4,1.1f);
                line(0,-12,-4,-16,0x6bfffddb,.8f);
            }
            c.restore();
        }
        void flower(float x,float y,float r,int col) {
            place(x,y,r/10f);
            for(int j=0;j<5;j++) {
                oval(0,-5,3.6f,5.5f,col); c.rotate(72);
            }
            dot(0,0,3.5f,0xffd39732); dot(-1,-.9f,1.5f,0xffffdb71);
            c.restore();
        }
        void garden() {
            int[] greens={0xb83f9086,0xc16ab290,0xc087b8ac,0xc03c8589,0xcf8bb36a};
            if(sun)sky(100,83,small?.81f:.74f,false);
            else {
                if(part)sky(131,56,.52f,false);
                cloudAt(100,wet||mist?64:90,.83f,false);
                weather(113);
            }
            for(int side=0;side<2;side++){
                c.save();
                if(side==1){c.translate(200,2);c.scale(-1,1);}
                bend(98,180,25,167,23,98,0xc4579273,small?4:1.7f);
                int count=small?5:10;
                for(int i=0;i<count;i++){
                    float f=i/(float)count, g=1-f;
                    float x=98*g*g+50*f*g+23*f*f,y=180*g*g+334*f*g+98*f*f;
                    float a=-75+f*73+(i%2==0?36:-35);
                    leaf(x,y,a,small?34:21+(i*7+side*5)%15,greens[(i+side*2)%5]);
                }
                if(!small) {
                    bend(60,170,32,153,42,125,0xff699c6f,1.2f);
                    flower(42,125,side==0?9:7,side==0?0xd5f6a570:0xe9efd18b);
                    flower(66,165,8,side==0?0xfff9e590:0xffeeb688);
                    dot(16,112,2.8f,0xa98bcfa7);dot(11,123,1.5f,0xb156a298);
                    drop(31,143,4,0x99bcf6ec,true);
                    if(fine) { dot(74,185,2,0xffc3d3a0);dot(54,179,2.5f,0xffebc975); }
                }
                c.restore();
            }
            if(sun&&!small)flower(99,174,12,0xfff1d187);
        }

        void kitten(float x,float y,float scale) {
            place(x,y,scale);
            final int brown=0xff644332,orange=0xfff5a351,cream=0xfffff4cf;
            Path head=new Path();
            head.moveTo(-27,-9); head.lineTo(-25,-32); head.quadTo(-24,-36,-20,-33);
            head.lineTo(-8,-21); head.quadTo(0,-23,10,-21);
            head.lineTo(23,-33);head.quadTo(26,-36,27,-31);
            head.lineTo(28,-6);head.cubicTo(36,11,18,19,1,19);
            head.cubicTo(-17,19,-37,11,-27,-9);head.close();
            fill(head,orange);edge(head,brown,2.6f);
            poly(0xffffc6a3,-23,-15,-22,-27,-13,-19);
            poly(0xffffc6a3,23,-15,23,-27,15,-19);
            oval(0,6,13,9,cream);oval(-14,-4,2.4f,3.5f,brown);oval(14,-4,2.4f,3.5f,brown);
            poly(brown,-3,0,3,0,0,4);
            bend(-6,5,-4,10,0,4,brown,1.6f);bend(0,4,4,10,6,5,brown,1.6f);
            for(int s=-1;s<=1;s+=2) {
                line(22*s,1,35*s,-1,brown,1.5f);line(22*s,5,33*s,8,brown,1.5f);
            }
            c.restore();
        }
        void toy() {
            if(sun)sky(100,small?100:88,small?1:.88f,true);
            else {
                if(part)sky(132,59,.56f,false);
                cloudAt(100,wet||mist?78:part?114:94,1,true);
                weather(139);
            }
            if(!small) {
                float k=wet||mist?.63f:.98f;
                float x=wet||mist?162:135, y=wet||mist?169:166;
                oval(x,y+18*k,38*k,4*k,0x3cedbb72);
                kitten(x,y,k);
                if(!wet&&!mist) {
                    star(39,142,7,0xffffb534);dot(57,161,4,0xffed8860);
                    star(24,53,5,0xff76b8c9);
                }
            }
        }
        void render() {
            if(t==2){scroll();return;}
            if(t==3){pixels();return;}
            if(t==5){folded();return;}
            if(t==6){garden();return;}
            if(t==7){toy();return;}
            if(t==0&&rain){umbrella(false);return;}
            if(sun){sky(100,100,1,true);return;}
            if(part) {
                boolean lightCloud=w==1;
                sky(lightCloud?90:126,lightCloud?85:71,lightCloud?.82f:.67f,false);
                cloudAt(lightCloud?122:93,129,lightCloud?.76f:.99f,t==4);
            }else {
                float cy=wet||mist?78:105;
                if(w==3&&!small) {
                    place(117,79,.76f);
                    fill(cloud(),t==1?0xff9eafc8:t==4?0xffc5e3ef:0xffbfd1db);
                    c.restore();
                    cy=118;
                }
                cloudAt(100,cy,1.02f,t==4);
                weather(138);
            }
        }
    }
}

