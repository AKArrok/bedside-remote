package local.bedside.remote;

import android.graphics.*;
import java.util.Random;

// Original sleeve for tracks with no art. The same drawing is used on the pairing screen.
final class BlueHour {
    private static final int SIZE=900;
    private static Bitmap sleeve;
    static synchronized Bitmap create(){
        if(sleeve!=null)return sleeve;
        Bitmap art=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(art);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(646,329,698,0xff552714,0xff100f10,Shader.TileMode.CLAMP));
        c.drawPaint(p);
        // Two ruled surfaces with varying thread density, like a folded length of silk.
        p.setStyle(Paint.Style.STROKE);
        Path thread=new Path();
        Random rng=new Random(91);
        for(int pass=0;pass<2;pass++){
            for(int i=0;i<=225;i++){
                float t=i/225f;
                float u=(float)Math.pow(t,1.65);
                thread.reset();
                if(pass==0){
                    thread.moveTo(-45,150+528*u);
                    thread.cubicTo(235,972-303*t,372,-182+564*u,688,215+165*t);
                    thread.cubicTo(826,381+232*t,825,435+195*t,990,538+230*t);
                    p.setShader(new LinearGradient(0,480,890,155,
                        new int[]{0xffb64c19,0xffffc17b,0xffb94c16,0xfff69a46,0xffffe9c5,0xff752608},
                        new float[]{0,.23f,.45f,.59f,.81f,1},Shader.TileMode.CLAMP));
                }else{
                    thread.moveTo(-80,632+360*u);
                    thread.cubicTo(237,125+260*t,390,939-154*t,647,646-330*u);
                    thread.cubicTo(785,489-305*u,866,323-288*u,999,366-352*u);
                    p.setShader(new LinearGradient(0,0,900,310,
                        new int[]{0xff9c3d0c,0xffff9a45,0xffffdc98,0xff9d3509,0xfffd8327,0xffffdfae},
                        new float[]{0,.3f,.46f,.68f,.84f,1},Shader.TileMode.CLAMP));
                }
                p.setStrokeWidth(.9f+rng.nextFloat()*.75f);
                p.setAlpha((int)((pass==0?155:201)*(1-.74*t)+rng.nextInt(37)));
                c.drawPath(thread,p);
            }
        }
        int[] row=new int[SIZE];
        for(int y=0;y<SIZE;y++){
            art.getPixels(row,0,SIZE,0,y,SIZE,1);
            for(int x=0;x<SIZE;x++){
                int v=row[x],n=rng.nextInt(14)-7;
                row[x]=Color.rgb(clamp(Color.red(v)+n),clamp(Color.green(v)+n),clamp(Color.blue(v)+n));
            }
            art.setPixels(row,0,SIZE,0,y,SIZE,1);
        }
        sleeve=art;
        return art;
    }
    private static int clamp(int value){return Math.min(255,Math.max(0,value));}
}
