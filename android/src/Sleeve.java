package local.bedside.remote;

import android.graphics.*;
import android.widget.ImageView;

// Rounded corners also work when drawing on a software Canvas.
final class Sleeve extends ImageView {
    private final Path clip=new Path();
    private final int corner;
    private final int tone;
    private Runnable request;
    Sleeve(MainActivity a,int radius){this(a,radius,null,null);}
    Sleeve(MainActivity a,int radius,String seed,Runnable request){
        super(a);
        corner=a.dp(radius);
        this.request=request;
        int[] colors={0xffbe7256,0xff567da6,0xffd6a955,0xff9779af,0xff428e87,0xffa95472,0xff648068};
        tone=seed==null?0:colors[Math.floorMod(seed.hashCode(),colors.length)];
        setScaleType(ScaleType.CENTER_CROP);
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        super.onSizeChanged(w,h,oldw,oldh);
        clip.reset();clip.addRoundRect(0,0,w,h,corner,corner,Path.Direction.CW);
    }
    @Override protected void onDraw(Canvas c){
        c.save();c.clipPath(clip);
        if(request!=null){post(request);request=null;}
        if(getDrawable()==null&&tone!=0){
            c.drawColor(tone);
            Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
            float x=getWidth()*.5f,y=getHeight()*.5f;
            ink.setColor(0xff191b24);c.drawCircle(x,y,x*.8f,ink);
            ink.setColor(0x38ffffff);ink.setStyle(Paint.Style.STROKE);
            for(int i=4;i<=7;i++)c.drawCircle(x,y,x*i*.1f,ink);
            ink.setStyle(Paint.Style.FILL);ink.setColor(0xffffe3ae);c.drawCircle(x,y,x*.29f,ink);
            ink.setColor(tone);c.drawCircle(x,y,x*.065f,ink);
        }else super.onDraw(c);
        c.restore();
    }
}
