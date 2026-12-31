package local.bedside.remote;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;

// A common 24-unit grid for the phone controls. The hit area stays larger
// than the glyph. TalkBack gets the action, including its current state.
final class Icon extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final float density;
    private String type;
    private int tint=0xfff9f9f7;
    private float size;
    Icon(Context c,String name,String label,int dp,Runnable action){
        super(c);
        density=getResources().getDisplayMetrics().density;
        size=dp;
        kind(name,label);
        setFocusable(true);
        setOnClickListener(v->action.run());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }
    void kind(String name,String label){type=name;setContentDescription(label);invalidate();}
    void color(int value){tint=value;invalidate();}
    void size(int dp){size=dp;invalidate();}
    @Override public CharSequence getAccessibilityClassName(){return "android.widget.Button";}
    @Override public void setPressed(boolean pressed){
        super.setPressed(pressed);
        float factor=pressed?.88f:1;
        animate().scaleX(factor).scaleY(factor).setDuration(pressed?75:150).start();
    }
    @Override public void setEnabled(boolean value){
        super.setEnabled(value);setAlpha(value?1f:.32f);
    }
    private void line(Canvas c,float... xy){
        path.reset();path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
        c.drawPath(path,p);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float s=Math.min(Math.min(getWidth(),getHeight()),size*density)/24;
        c.save();c.translate((getWidth()-24*s)/2,(getHeight()-24*s)/2);c.scale(s,s);
        p.setColor(tint);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(1.85f);p.setStrokeJoin(Paint.Join.ROUND);
        switch(type){
            case "rewind":case "advance":
                c.save();
                if(type.equals("rewind"))c.scale(-1,1,12,12);
                p.setStrokeWidth(1.55f);c.drawArc(3,4,21,22,-47,319,false,p);
                line(c,10,1,13,4,10,7);c.restore();
                p.setTextSize(9);p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);c.drawText("10",12,16.5f,p);break;
            case "lyrics":
                c.drawRoundRect(3,4,21,18,4,4,p);
                line(c,8,18,6,21);line(c,7,9,17,9);line(c,7,13,13,13);break;
            case "mark":
                p.setStrokeWidth(2.7f);
                for(int i=0;i<5;i++){int h=new int[]{3,7,10,5,2}[i];line(c,2+5*i,12-h,2+5*i,12+h);}break;
            case "play":
                p.setStyle(Paint.Style.FILL);path.reset();path.moveTo(6,4);
                path.quadTo(6,1.7f,8,3);path.lineTo(21,11);path.quadTo(22.5f,12,21,13);
                path.lineTo(8,21);path.quadTo(6,22.3f,6,20);path.close();c.drawPath(path,p);break;
            case "pause":
                p.setStyle(Paint.Style.FILL);c.drawRoundRect(5,3,10,21,1,1,p);c.drawRoundRect(14,3,19,21,1,1,p);break;
            case "back":case "forward":
                if(type.equals("back"))c.scale(-1,1,12,12);
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(18,4,21,20,1.1f,1.1f,p);
                path.reset();path.moveTo(3,5);path.quadTo(3,3,5,4.1f);path.lineTo(17,11);
                path.quadTo(18.5f,12,17,13);path.lineTo(5,19.9f);path.quadTo(3,21,3,19);path.close();c.drawPath(path,p);break;
            case "shuffle":
                line(c,3,6,6,6,15,18,21,18);line(c,18,15,21,18,18,21);
                line(c,3,18,6,18,9,14);line(c,13,9,15,6,21,6);line(c,18,3,21,6,18,9);break;
            case "loop":case "one":
                for(int i=0;i<2;i++){
                    path.reset();path.moveTo(3,11);path.lineTo(3,9);path.quadTo(3,5.5f,6.5f,5.5f);path.lineTo(19,5.5f);c.drawPath(path,p);
                    line(c,16,2.5f,19,5.5f,16,8.5f);c.rotate(180,12,12);
                }
                if(type.equals("one"))line(c,10.5f,11,12.5f,9.5f,12.5f,14.5f);break;
            case "like":case "heart":
                if(type.equals("like"))p.setStyle(Paint.Style.FILL);
                path.reset();path.moveTo(12,21);path.cubicTo(10,19,2,14,2,8.8f);
                path.cubicTo(2,2.8f,8.5f,1.3f,12,6);path.cubicTo(15.5f,1.3f,22,2.8f,22,8.8f);
                path.cubicTo(22,14,14,19,12,21);c.drawPath(path,p);break;
            case "moon":
                path.reset();path.moveTo(10,2.5f);path.cubicTo(6,11,14,17,21,13.5f);
                path.cubicTo(19,24,4,24,2.8f,13);path.quadTo(2,5,10,2.5f);c.drawPath(path,p);
                line(c,17,3,17,8);line(c,14.5f,5.5f,19.5f,5.5f);break;
            case "search":
                c.drawCircle(10.5f,10.5f,7.3f,p);line(c,16,16,21,21);break;
            case "timer":
                c.drawCircle(12,13.5f,8.3f,p);line(c,12,9,12,13.5f,15,15.5f);
                line(c,10,2,14,2);line(c,18,6,20,4);break;
            case "queue":
                p.setStyle(Paint.Style.FILL);line(c,3,3,10,7,3,11,3,3);
                p.setStyle(Paint.Style.STROKE);line(c,13,7,21,7);line(c,3,14,21,14);line(c,3,20,17,20);break;
            case "headphones":
                c.drawArc(3,3,21,21,180,180,false,p);
                c.drawRoundRect(3,12,8,20,1.5f,1.5f,p);c.drawRoundRect(16,12,21,20,1.5f,1.5f,p);break;
            case "books":
                line(c,4,4,4,20);line(c,9,4,9,20);line(c,14,4,20,19);break;
            case "down":line(c,6,9,12,15,18,9);break;
            case "close":line(c,6,6,18,18);line(c,6,18,18,6);break;
            case "more":
                p.setStyle(Paint.Style.FILL);for(int i=0;i<3;i++)c.drawCircle(5+i*7,12,1.8f,p);break;
        }
        c.restore();
    }
}
