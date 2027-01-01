package local.bedside.remote;

import android.graphics.*;
import android.widget.ImageView;

// Rounded corners also work when drawing on a software Canvas.
final class Sleeve extends ImageView {
    private final Path clip=new Path();
    private final int corner;
    private final int tone;
    static Bitmap decode(byte[] data,int limit){
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(data,0,data.length,bounds);
        if(bounds.outWidth<1||bounds.outHeight<1||bounds.outWidth>limit||bounds.outHeight>limit)return null;
        return BitmapFactory.decodeByteArray(data,0,data.length);
    }
    Sleeve(MainActivity a,int radius){this(a,radius,0);}
    Sleeve(MainActivity a,int radius,int tone){
        super(a);
        corner=a.dp(radius);
        this.tone=tone;
        setScaleType(ScaleType.CENTER_CROP);
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        super.onSizeChanged(w,h,oldw,oldh);
        clip.reset();clip.addRoundRect(0,0,w,h,corner,corner,Path.Direction.CW);
    }
    @Override protected void onDraw(Canvas c){
        c.save();c.clipPath(clip);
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
