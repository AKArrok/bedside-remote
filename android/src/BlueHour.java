package local.bedside.remote;

import android.graphics.*;
import java.util.Random;

// Original fallback artwork. Draw once per screen, never during seek updates.
final class BlueHour {
    private final Bitmap art=Bitmap.createBitmap(900,900,Bitmap.Config.ARGB_8888);
    private final Canvas c=new Canvas(art);
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random=new Random(132);
    private void color(int color){p.setShader(null);p.setColor(color);}
    private void fade(int start,int end,int... colors){
        p.setShader(new LinearGradient(0,start,0,end,colors,null,Shader.TileMode.CLAMP));
        c.drawRect(0,start,900,end,p);
    }
    private void ridge(int ink,float start,float end,int variation){
        Path path=new Path();path.moveTo(0,900);
        for(int i=0;i<=900;i+=3){
            double t=i/900d;
            float y=(float)(start+(end-start)*t+variation*(Math.sin(t*14)+.4*Math.cos(t*29)+.23*Math.sin(t*66)+.16*Math.sin(t*114)));
            path.lineTo(i,y+random.nextInt(6));
        }
        path.lineTo(900,900);path.close();color(ink);c.drawPath(path,p);
    }
    private void pine(int x,int y,int height){
        c.drawRect(x-2,y-height,x+2,y,p);
        for(int i=1;i<38;i++){
            float u=i/40f,w=height*u*(.11f+.08f*random.nextFloat());
            float tip=y-height+height*.9f*u;
            Path b=new Path();b.moveTo(x,tip-height*.08f);
            b.lineTo(x-w,tip+w*.38f);b.lineTo(x,tip);b.lineTo(x+w,tip+w*.38f);
            c.drawPath(b,p);
        }
    }
    static Bitmap create(){return new BlueHour().paint();}
    private Bitmap paint(){
        fade(0,546,0xff0e2546,0xff235b78,0xff739da5,0xffefad87,0xffffcf8f);
        for(int i=0;i<220;i++){
            color(Color.argb(55+random.nextInt(175),244,248,240));
            c.drawCircle(random.nextInt(900),random.nextInt(355),random.nextFloat()*1.7f,p);
        }
        p.setAlpha(255);
        p.setShader(new RadialGradient(332,337,284,0x8affbe7d,0x00ffbe7d,Shader.TileMode.CLAMP));
        c.drawCircle(332,337,285,p);
        color(0xffffe2a5);c.drawCircle(332,337,132,p);
        for(int i=0;i<45;i++){
            color(0x3dffe2aa);
            float x=random.nextInt(900),y=320+random.nextInt(180);
            c.drawOval(x-120,y,x+random.nextInt(140),y+random.nextInt(5),p);
        }
        ridge(0xffaa7a78,395,477,29);
        ridge(0xff826b77,490,406,24);
        ridge(0xff51566e,408,552,23);
        ridge(0xff314764,567,439,19);
        fade(533,900,0xffe4a888,0xff8a8391,0xff376581,0xff13304d,0xff0a1b32);
        for(int i=0;i<1450;i++){
            int y=534+random.nextInt(365),x=random.nextInt(900);
            color((i%2==0)?0x35548290:0x31ffe3b3);
            c.drawRect(x,y,x+random.nextInt(86),y+1+random.nextInt(3),p);
        }
        for(int i=0;i<275;i++){
            int y=534+random.nextInt(360);
            float x=332+(float)random.nextGaussian()*(20+(y-534)/6f);
            color(Color.argb(50+random.nextInt(155),255,205,137));
            c.drawRect(x-19,y,x+random.nextInt(40),y+random.nextInt(4),p);
        }
        color(0xff172f4b);
        Path prom=new Path();prom.moveTo(900,463);prom.lineTo(820,490);prom.lineTo(766,504);
        prom.lineTo(732,505);prom.lineTo(633,523);prom.lineTo(581,549);prom.lineTo(469,569);prom.lineTo(900,569);
        c.drawPath(prom,p);
        for(int i=0;i<65;i++){int x=760+random.nextInt(145);pine(x,533-(x-760)/3,25+random.nextInt(70));}
        Path tower=new Path();tower.moveTo(658,523);tower.lineTo(667,416);tower.lineTo(684,416);tower.lineTo(694,523);
        color(0xffffd195);c.drawPath(tower,p);
        color(0xff23324c);c.drawRect(675,421,685,517,p);
        c.drawRect(658,413,693,421,p);c.drawRect(664,394,687,415,p);
        color(0xffffe9ab);c.drawRect(665,398,685,412,p);
        color(0xff26354a);c.drawRect(674,378,677,394,p);
        Path roof=new Path();roof.moveTo(658,395);roof.lineTo(676,383);roof.lineTo(693,395);c.drawPath(roof,p);
        for(int i=0;i<52;i++){
            int x=590+random.nextInt(309);color(0xfff9b578);
            c.drawCircle(x,558-(x-590)/7-random.nextInt(18),1+random.nextFloat()*2,p);
        }
        color(0xff0a2035);
        for(int i=0;i<175;i++){
            int x=random.nextInt(300);pine(x,671+x/3,20+random.nextInt(130)*(320-x)/250);
        }
        ridge(0xff0a2035,612,1130,22);
        ridge(0xff081b2e,1130,715,22);
        for(int i=0;i<80;i++){
            int x=700+random.nextInt(200);pine(x,840-(x-700)/2,random.nextInt(100)+30);
        }
        for(int i=0;i<54000;i++){
            color(i%2==0?0x15fff8df:0x14041320);
            int x=random.nextInt(900),y=random.nextInt(900);
            c.drawRect(x,y,x+2,y+2,p);
        }
        return art;
    }
}
