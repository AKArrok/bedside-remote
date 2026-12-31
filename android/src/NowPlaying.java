package local.bedside.remote;

import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;

final class NowPlaying extends LinearLayout {
    private static final int WHITE=0xfffdf9f3,SOFT=0xffcbc5c0,ACCENT=0xffffbd89,INK=0xff221610;
    private final MainActivity a;
    private final Panels panel;
    final ImageView cover;
    private final FrameLayout jacket;
    private final ImageView previousArt;
    private final LinearLayout copy;
    private int direction=1;
    private long requestedAt;
    private android.animation.ValueAnimator textFade,lightFade;
    private final TextView title,artist,left,right,output,sleepTime,upNext,nextTitle,info;
    private final Icon exitLarge,prev,toggle,next,shuffle,loop,heart,night,timer,library,books,rewind,forward;
    private final LinearLayout queue,content;
    private final Timeline seek;
    private String dragTrack,dragZone,track="",zone="";
    private boolean dragging,dim,large,remaining;
    private int fog=0xff793b1f;
    private final boolean landscape;
    private int dp(int n){return a.dp(n);}
    private LinearLayout row(LinearLayout parent){
        LinearLayout v=a.column(parent);v.setOrientation(HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private TextView text(LinearLayout parent,String value,int size,int color){
        TextView t=a.label(parent,value,size,color);
        t.setPadding(0,0,0,0);t.setIncludeFontPadding(false);
        t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
    private Icon icon(LinearLayout parent,String type,String label,int size,int hit,Runnable click){
        Icon v=new Icon(a,type,label,size,click);
        parent.addView(v,new LayoutParams(dp(hit),dp(48)));return v;
    }
    private void gap(LinearLayout parent,int min,float weight){
        parent.addView(new Space(a),new LayoutParams(1,dp(min),weight));
    }
    private void mode(String name,boolean enabled){a.getPreferences(0).edit().putBoolean(name,enabled).apply();}

    private Icon ornament(LinearLayout parent,String type,int size,int color){
        Icon glyph=icon(parent,type,"",size,size+3,()->{});
        glyph.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        glyph.setClickable(false);glyph.setFocusable(false);glyph.color(color);
        return glyph;
    }
    private void shade(int gravity,int height,int opacity){
        View shadow=new View(a);
        shadow.setBackground(new GradientDrawable(gravity==Gravity.TOP?GradientDrawable.Orientation.TOP_BOTTOM:GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{opacity<<24,0}));
        jacket.addView(shadow,new FrameLayout.LayoutParams(-1,dp(height),gravity));
    }
    NowPlaying(MainActivity activity,Panels owner,LinearLayout host){
        super(activity);a=activity;panel=owner;
        int w=getResources().getDisplayMetrics().widthPixels,h=getResources().getDisplayMetrics().heightPixels;
        landscape=w>h&&w>=dp(600);
        dim=a.getPreferences(0).getBoolean("night",false);
        large=a.getPreferences(0).getBoolean("large",false);
        remaining=a.getPreferences(0).getBoolean("remaining",true);
        setOrientation(landscape?HORIZONTAL:VERTICAL);setGravity(Gravity.CENTER);
        int side=w<dp(360)?dp(13):dp(18);
        setPadding(side,dp(14),side,dp(14));
        host.setGravity(Gravity.CENTER_HORIZONTAL);
        host.addView(this,new LayoutParams(w>dp(496)&&!landscape?dp(496):-1,-2,1));
        jacket=new FrameLayout(a);
        GradientDrawable frame=a.surface(0xff161313);frame.setCornerRadius(dp(22));
        jacket.setBackground(frame);jacket.setClipToOutline(true);jacket.setElevation(dp(10));
        previousArt=new Sleeve(a,0);previousArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
        previousArt.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        jacket.addView(previousArt,new FrameLayout.LayoutParams(-1,-1));
        cover=new Sleeve(a,0);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cover.setContentDescription("专辑封面，点按或下滑查找专辑，左右滑动切歌，上滑打开队列");
        cover.setOnClickListener(v->panel.albumSearch());
        cover.setOnLongClickListener(v->{panel.options();return true;});
        swipe();
        jacket.addView(cover,new FrameLayout.LayoutParams(-1,-1));
        shade(Gravity.TOP,100,133);shade(Gravity.BOTTOM,174,234);
        LinearLayout head=a.column(null);head.setOrientation(HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(16),dp(9),dp(9),0);
        jacket.addView(head,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        exitLarge=icon(head,"down","退出床头大按键",23,44,()->large(false));
        exitLarge.setBackground(a.press(0x31ffffff,24));
        LinearLayout target=row(head);target.setLayoutParams(new LayoutParams(0,dp(48),1));
        target.setOnClickListener(v->panel.devices());
        target.setOnLongClickListener(v->{if(a.remote!=null&&a.remote.api>=5)panel.openSignal();return true;});
        ornament(target,"headphones",19,WHITE);
        output=text(target,"",14,WHITE);output.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        output.setPadding(dp(7),0,dp(4),0);output.setMaxWidth(dp(145));
        output.setLayoutParams(new LayoutParams(-2,-2));ornament(target,"down",14,WHITE);
        icon(head,"more","更多操作",25,48,panel::options);
        LinearLayout meta=a.column(null);meta.setOrientation(HORIZONTAL);meta.setGravity(Gravity.CENTER_VERTICAL);
        meta.setPadding(dp(20),0,dp(13),dp(21));
        jacket.addView(meta,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        copy=a.column(meta);copy.setLayoutParams(new LayoutParams(0,-2,1));
        title=text(copy,"",w<dp(360)||landscape?26:33,WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);title.setLetterSpacing(-.038f);
        title.setSingleLine(false);title.setMaxLines(2);
        artist=text(copy,"",16,0xffe2dad2);artist.setPadding(0,dp(5),0,0);
        copy.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        heart=icon(meta,"heart","收藏当前歌曲",25,48,panel::favorite);
        heart.setOnLongClickListener(v->{panel.openCollection();return true;});
        heart.setBackground(a.press(0x21ffffff,25));
        LayoutParams sleeve=new LayoutParams(w-side*2,w-side*2);
        if(landscape)sleeve.rightMargin=dp(18);
        addView(jacket,sleeve);
        content=a.column(null);
        addView(content,landscape?new LayoutParams(0,-2,1):new LayoutParams(-1,-2,1));
        gap(content,landscape?0:13,.8f);
        LinearLayout tools=row(content);tools.setGravity(Gravity.CENTER);
        timer=icon(tools,"timer","睡眠定时",22,48,panel::sleep);
        night=icon(tools,"moon","夜间模式",21,48,()->{dim=!dim;mode("night",dim);appearance();});
        LinearLayout middle=row(tools);middle.setGravity(Gravity.CENTER);
        middle.setLayoutParams(new LayoutParams(0,dp(48),1));
        middle.setOnClickListener(v->panel.openSignal());
        middle.setContentDescription("查看信号路径");
        ornament(middle,"mark",16,ACCENT);
        info=text(middle,"信号路径",13,ACCENT);info.setPadding(dp(7),0,0,0);
        info.setLayoutParams(new LayoutParams(-2,-2));
        info.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        shuffle=icon(tools,"shuffle","随机播放",22,48,()->panel.command("shuffle",!panel.current().optBoolean("shuffle"),null));
        loop=icon(tools,"loop","列表循环",23,48,()->{
            String mode=panel.current().optString("loop");
            panel.command("loop","disabled".equals(mode)?"loop":"loop".equals(mode)?"loop_one":"disabled",null);
        });
        gap(content,landscape?0:8,.42f);
        seek=new Timeline(a);
        content.addView(seek,new LayoutParams(-1,dp(56)));
        LinearLayout times=row(content);
        times.setPadding(dp(5),0,dp(5),0);
        left=text(times,"",13,SOFT);left.setLayoutParams(new LayoutParams(0,-2,1));
        left.setOnLongClickListener(v->{if(seek.isEnabled())panel.command("seek",0,track);return true;});
        sleepTime=text(times,"",13,ACCENT);sleepTime.setOnClickListener(v->panel.sleep());
        sleepTime.setTypeface(Typeface.DEFAULT_BOLD);
        right=text(times,"",13,SOFT);right.setGravity(Gravity.END);
        right.setLayoutParams(new LayoutParams(0,-2,1));
        left.setMinimumHeight(dp(30));left.setGravity(Gravity.CENTER_VERTICAL);
        right.setMinimumHeight(dp(30));right.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        left.setFontFeatureSettings("tnum");right.setFontFeatureSettings("tnum");
        right.setOnClickListener(v->{remaining=!remaining;mode("remaining",remaining);timestamp(seek.getProgress());});
        times.setMinimumHeight(dp(28));
        scrub();
        gap(content,landscape?1:6,.5f);
        LinearLayout transport=row(content);transport.setGravity(Gravity.CENTER);
        rewind=icon(transport,"rewind","后退 10 秒",25,48,()->skip(-10));
        prev=icon(transport,"back","上一首",36,64,()->control("previous"));
        toggle=icon(transport,"play","播放",38,76,()->control(a.remote.allowed("pause")?"pause":"play"));
        toggle.color(INK);
        next=icon(transport,"forward","下一首",36,64,()->control("next"));
        forward=icon(transport,"advance","前进 10 秒",25,48,()->skip(10));
        layoutKeys();
        gap(content,landscape?6:16,1.1f);
        LinearLayout foot=row(content);foot.setPadding(dp(10),dp(8),dp(6),dp(8));
        GradientDrawable dock=a.surface(0x13ffffff);dock.setCornerRadius(dp(23));dock.setStroke(1,0x22ffffff);foot.setBackground(dock);
        queue=row(foot);queue.setLayoutParams(new LayoutParams(0,dp(48),1));
        queue.setOnClickListener(v->panel.openQueue());
        ornament(queue,"queue",23,ACCENT).setPadding(dp(4),0,0,0);
        LinearLayout summary=a.column(queue);summary.setLayoutParams(new LayoutParams(0,-2,1));
        summary.setPadding(dp(12),0,dp(5),0);
        upNext=text(summary,"播放队列",12,SOFT);
        nextTitle=text(summary,"",15,WHITE);nextTitle.setPadding(0,dp(3),0,0);
        nextTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        icon(foot,"lyrics","歌词",22,48,panel::openLyrics);
        library=icon(foot,"search","搜索曲库",22,49,()->panel.openLibrary(""));
        books=icon(foot,"books","我的音乐",22,49,panel::openCollection);
        artwork(null);
    }
    private void control(String op){
        if(a.remote!=null&&a.remote.allowed(op)){
            if("next".equals(op)||"previous".equals(op)){
                direction="next".equals(op)?1:-1;
                requestedAt=android.os.SystemClock.elapsedRealtime();
            }
            a.remote.send(op);
        }
    }
    private void skip(int seconds){
        if(!seek.isEnabled()||dragging)return;
        int value=Math.max(0,Math.min(seek.getMax(),seek.getProgress()+seconds));
        if(value!=seek.getProgress())panel.command("seek",value,track);
    }
    private void timestamp(int position){
        int length=panel.current().optInt("length",-1);
        right.setText(remaining&&position>=0&&length>0?"−"+Panels.time(Math.max(0,length-position)):Panels.time(length));
        right.setContentDescription(remaining?"切换为总时长":"切换为剩余时间");
    }
    void preview(String song,String performer){
        JSONObject z=panel.current();
        int count=z.optInt("queueCount",-1);
        upNext.setText(song.isEmpty()?"播放队列":"下一首");
        String caption=song.isEmpty()?(count>=0?count+" 首":"查看队列"):song+(performer.isEmpty()?"":"  ·  "+performer);
        nextTitle.setText(caption);
        queue.setContentDescription("播放队列，"+upNext.getText()+" "+caption);
    }
    void fit(int width,int height){
        if(width<=0||height<=0)return;
        int available=Math.min(width,dp(496))-getPaddingLeft()-getPaddingRight();
        int reserved=dp(329)+(large?dp(22):0)+Math.max(0,left.getLineHeight()-dp(18));
        int edge=landscape?Math.min((int)(width*.41f),height-dp(32)):Math.min(available,height-reserved);
        LayoutParams lp=(LayoutParams)jacket.getLayoutParams();
        lp.width=lp.height=Math.max(dp(192),edge);
        int lines=edge<dp(245)?1:2;
        if(title.getMaxLines()!=lines)title.setMaxLines(lines);
        int max=Math.max(dp(55),edge-dp(134)-(large?dp(44):0));
        if(output.getMaxWidth()!=max)output.setMaxWidth(max);
    }
    boolean large(){return large;}
    void large(boolean on){large=on;mode("large",large);layoutKeys();}
    private void layoutKeys(){
        exitLarge.setVisibility(large?VISIBLE:GONE);
        int height=landscape?62:large?100:78;
        boolean compact=getResources().getDisplayMetrics().widthPixels<dp(360);
        if(compact&&!large)height=66;
        for(Icon x:new Icon[]{rewind,forward,shuffle,loop})x.setVisibility(large?GONE:VISIBLE);
        for(Icon x:new Icon[]{prev,next,toggle}){
            boolean center=x==toggle;
            LayoutParams p=(center&&!large)?new LayoutParams(dp(height),dp(height)):new LayoutParams(0,dp(height),1);
            if(large){p.leftMargin=dp(3);p.rightMargin=dp(3);}
            x.setLayoutParams(p);
            x.size(large?48:center?38:compact?30:35);
            x.setBackground(a.press(center?WHITE:large?0x20ffffff:0,large?26:50));
        }
    }
    private void appearance(){
        WindowManager.LayoutParams p=a.getWindow().getAttributes();
        p.screenBrightness=dim?.08f:WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        a.getWindow().setAttributes(p);
        if(lightFade!=null)lightFade.cancel();
        a.atmosphere(fog,dim);cover.setAlpha(dim?.43f:1f);
        night.setBackground(a.press(dim?0x26ffc895:0,24));
        night.color(dim?ACCENT:WHITE);night.setSelected(dim);
        night.setContentDescription(dim?"退出夜间模式":"夜间模式");
    }
    void artwork(Bitmap image){
        boolean mix=motion()&&cover.getDrawable()!=null;
        int from=fog;
        previousArt.animate().cancel();cover.animate().cancel();
        previousArt.setImageDrawable(mix?cover.getDrawable():null);
        cover.setImageBitmap(image==null?a.mural():image);
        fog=0xff693416;
        if(image!=null){
            int r=0,g=0,b=0,weight=0;
            for(int y=1;y<20;y+=2)for(int x=1;x<20;x+=2){
                int pixel=image.getPixel(x*image.getWidth()/20,y*image.getHeight()/20);
                int red=Color.red(pixel),green=Color.green(pixel),blue=Color.blue(pixel);
                int n=32+Math.max(red,Math.max(green,blue))-Math.min(red,Math.min(green,blue));
                r+=n*red;g+=n*green;b+=n*blue;weight+=n;
            }
            fog=Color.rgb(18+r/weight/2,20+g/weight/2,26+b/weight/2);
        }
        if(!mix){appearance();return;}
        float opacity=dim?.43f:1f;
        previousArt.setAlpha(opacity);
        previousArt.setTranslationX(0);
        previousArt.animate().alpha(0).translationX(-direction*dp(16)).setDuration(330)
            .withEndAction(()->previousArt.setImageDrawable(null)).start();
        cover.setAlpha(0f);cover.setTranslationX(direction*dp(22));
        cover.setScaleX(1.045f);cover.setScaleY(1.045f);
        cover.animate().alpha(opacity).translationX(0).translationY(0).scaleX(1f).scaleY(1f)
            .setInterpolator(new android.view.animation.PathInterpolator(.22f,.65f,.25f,1f)).setDuration(420).start();
        if(lightFade!=null)lightFade.cancel();
        if(!dim&&from!=fog){
            lightFade=android.animation.ValueAnimator.ofArgb(from,fog);
            lightFade.setDuration(420);
            lightFade.addUpdateListener(v->a.atmosphere((Integer)v.getAnimatedValue(),false));
            lightFade.start();
        }
    }
    private boolean motion(){return isShown()&&isLaidOut()&&android.animation.ValueAnimator.areAnimatorsEnabled();}
    // Keep the previous lettering at its original baseline even when the new title wraps.
    private void transitionText(){
        if(textFade!=null)textFade.cancel();
        if(!motion()||copy.getWidth()<1||copy.getHeight()<1)return;
        Bitmap text=Bitmap.createBitmap(copy.getWidth(),copy.getHeight(),Bitmap.Config.ARGB_8888);
        copy.draw(new Canvas(text));
        android.graphics.drawable.BitmapDrawable old=new android.graphics.drawable.BitmapDrawable(getResources(),text);
        int x=copy.getLeft()+((View)copy.getParent()).getLeft();
        int y=copy.getTop()+((View)copy.getParent()).getTop();
        old.setBounds(x,y,x+text.getWidth(),y+text.getHeight());
        jacket.getOverlay().add(old);
        final int distance=direction*dp(32);
        textFade=android.animation.ValueAnimator.ofFloat(0,1);
        textFade.setDuration(360);
        textFade.setInterpolator(new android.view.animation.PathInterpolator(.25f,.45f,.25f,1f));
        textFade.addUpdateListener(v->{
            float t=(Float)v.getAnimatedValue();
            old.setAlpha((int)(255*Math.max(0f,1-2*t)));
            old.setBounds(x-(int)(distance*t),y,x+text.getWidth()-(int)(distance*t),y+text.getHeight());
            copy.setTranslationX(distance*(1-t));copy.setAlpha(Math.max(0,(t-.25f)/.75f));
        });
        textFade.addListener(new android.animation.AnimatorListenerAdapter(){
            public void onAnimationEnd(android.animation.Animator animation){
                jacket.getOverlay().remove(old);copy.setTranslationX(0);copy.setAlpha(1f);
            }
        });
        textFade.start();
    }
    private void swipe(){
        cover.setOnTouchListener(new OnTouchListener(){
            float startX,startY;
            int axis;
            public boolean onTouch(View v,MotionEvent event){
                float dx=event.getRawX()-startX,dy=event.getRawY()-startY;
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    cover.animate().cancel();cover.setScaleX(1);cover.setScaleY(1);cover.setAlpha(dim?.43f:1f);
                    startX=event.getRawX();startY=event.getRawY();axis=0;
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                }else if(action==MotionEvent.ACTION_MOVE){
                    if(axis==0&&Math.max(Math.abs(dx),Math.abs(dy))>dp(16)){
                        axis=Math.abs(dx)>Math.abs(dy)?1:2;
                        v.cancelLongPress();v.setPressed(false);
                    }
                    if(axis==1)v.setTranslationX(Math.max(-dp(22),Math.min(dp(22),dx*.18f)));
                    if(axis==2)v.setTranslationY(Math.max(-dp(18),Math.min(dp(18),dy*.15f)));
                }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    v.animate().translationX(0).translationY(0).setDuration(165).start();
                    if(axis==0)return false;
                    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
                    v.onTouchEvent(cancel);cancel.recycle();
                    if(action==MotionEvent.ACTION_UP&&a.remote!=null){
                        if(axis==1&&Math.abs(dx)>dp(70)&&Math.abs(dx)>Math.abs(dy)*1.55f)
                            control(dx<0?"next":"previous");
                        if(axis==2&&Math.abs(dy)>dp(70)&&Math.abs(dy)>Math.abs(dx)*1.55f){
                            if(dy<0&&queue.isEnabled())panel.openQueue();
                            if(dy>0&&library.isEnabled())panel.albumSearch();
                        }
                    }
                    return true;
                }
                return false;
            }
        });
    }
    private void scrub(){
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){dragging=true;dragTrack=track;dragZone=zone;}
            public void onProgressChanged(SeekBar bar,int value,boolean user){
                bar.invalidate();
                if(user){left.setText(Panels.time(value));timestamp(value);}
            }
            public void onStopTrackingTouch(SeekBar bar){
                dragging=false;
                if(!bar.isEnabled()||!zone.equals(dragZone)||!track.equals(dragTrack)){panel.toast("播放区或歌曲已变，取消跳转");return;}
                panel.command("seek",bar.getProgress(),dragTrack);
            }
        });
    }
    void update(JSONObject z){
        if(z==null){zone="";track="";dragging=false;return;}
        RemoteService service=a.remote;
        int api=service.api;
        if(!track.isEmpty()&&!track.equals(z.optString("track"))&&!z.optString("track").isEmpty()){
            if(android.os.SystemClock.elapsedRealtime()-requestedAt>3000)direction=1;
            transitionText();requestedAt=0;
        }
        zone=z.optString("id");track=z.optString("track");
        title.setText(z.optString("title").isEmpty()?"暂无曲目":z.optString("title"));
        String by=z.optString("artist"),album=z.optString("album");
        artist.setText(by.isEmpty()?album:album.isEmpty()?by:by+"   ·   "+album);
        output.setText(Panels.outputs(z));
        ((View)output.getParent()).setContentDescription("选择播放设备，当前 "+output.getText());
        int length=z.optInt("length",-1),pos=z.optInt("position",-1);
        if(!dragging){
            seek.setMax(Math.max(1,length-1));seek.setProgress(Math.max(0,pos));
            left.setText(Panels.time(pos));timestamp(pos);
        }
        boolean seekable=api>=3&&z.optBoolean("seekable");
        if(dragging&&(!seekable||!zone.equals(dragZone)||!track.equals(dragTrack))){
            dragTrack=null;dragging=false;
        }
        seek.setEnabled(seekable);
        rewind.setEnabled(seekable&&pos>0);forward.setEnabled(seekable&&pos<length-1);
        ((View)info.getParent()).setEnabled(api>=5);
        ((View)info.getParent()).setAlpha(api>=5?1:.38f);
        boolean pause=service.allowed("pause");
        toggle.kind(pause?"pause":"play",pause?"暂停":"播放");
        toggle.setEnabled(pause||service.allowed("play"));
        prev.setEnabled(service.allowed("previous"));next.setEnabled(service.allowed("next"));
        boolean random=z.optBoolean("shuffle");
        shuffle.setEnabled(!z.isNull("shuffle"));shuffle.color(random?ACCENT:WHITE);
        shuffle.setSelected(random);shuffle.setContentDescription(random?"关闭随机":"开启随机");
        String mode=z.optString("loop");
        boolean repeat="loop".equals(mode)||"loop_one".equals(mode);
        loop.setEnabled(!z.isNull("loop"));loop.color(repeat?ACCENT:WHITE);
        loop.kind("loop_one".equals(mode)?"one":"loop","loop_one".equals(mode)?"关闭循环":"loop".equals(mode)?"单曲循环":"列表循环");
        timer.setEnabled(api>=3);
        String remaining=z.optInt("sleep")>0?Panels.time(z.optInt("sleep")):z.optInt("sleepTracks")>0?z.optInt("sleepTracks")+" 首":"";
        timer.color(remaining.isEmpty()?WHITE:ACCENT);
        sleepTime.setText("定时  "+remaining);sleepTime.setVisibility(remaining.isEmpty()?GONE:VISIBLE);
        queue.setEnabled(api>=3);queue.setAlpha(api>=3?1:.4f);library.setEnabled(api>=4);
        heart.setEnabled(!z.isNull("favorite")&&!z.optString("title").isEmpty());
        boolean saved=z.optBoolean("favorite");
        heart.kind(saved?"like":"heart",saved?"取消收藏":"收藏当前歌曲");heart.color(saved?ACCENT:WHITE);
        books.setEnabled(api>=6&&!z.isNull("favorite"));
    }
    private static final class Timeline extends SeekBar {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float unit;
        Timeline(MainActivity a){
            super(a);unit=getResources().getDisplayMetrics().density;
            setPadding(a.dp(6),0,a.dp(6),0);setContentDescription("播放进度");
            setThumb(null);setProgressDrawable(new ColorDrawable(Color.TRANSPARENT));setBackground(null);
        }
        @Override protected synchronized void onDraw(Canvas c){
            float inset=getPaddingLeft(),width=getWidth()-inset*2,y=getHeight()/2f;
            float fraction=getProgress()/(float)Math.max(1,getMax());
            int count=Math.max(12,Math.round(width/(unit*4)));
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(unit*1.45f);
            for(int i=0;i<=count;i++){
                float x=inset+width*i/count;
                float size=unit*(i%10==0?15:i%5==0?10:6);
                p.setColor(i<=count*fraction?ACCENT:0x48ffffff);
                c.drawLine(x,y-size,x,y+size,p);
            }
            if(isEnabled()){
                float x=inset+width*fraction;
                p.setColor(WHITE);p.setStrokeWidth(unit*(isPressed()?4:2.6f));
                c.drawLine(x,y-unit*21,x,y+unit*21,p);
            }
        }
    }
}
