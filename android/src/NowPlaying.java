package local.bedside.remote;

import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;

final class NowPlaying extends LinearLayout {
    private static final int WHITE=0xfffafaf8,SOFT=0xffbdc0cb,MINT=0xff9be8c2,INK=0xff101115;
    private final MainActivity a;
    private final Panels panel;
    final ImageView cover;
    private final TextView title,artist,left,right,output,sleepTime,brand;
    private final Icon mark,exitLarge;
    private final Icon prev,toggle,next,shuffle,loop,heart,night,timer,library,queue,books;
    private final SeekBar seek;
    private final LinearLayout transport,content;
    private String dragTrack,dragZone,track="",zone="";
    private boolean dragging,dim,large;
    private int fog=0xff426179;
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
    NowPlaying(MainActivity activity,Panels owner,LinearLayout host){
        super(activity);a=activity;panel=owner;
        int w=getResources().getDisplayMetrics().widthPixels,h=getResources().getDisplayMetrics().heightPixels;
        landscape=w>h&&w>=dp(600);
        dim=a.getPreferences(0).getBoolean("night",false);
        large=a.getPreferences(0).getBoolean("large",false);
        setOrientation(landscape?HORIZONTAL:VERTICAL);
        setGravity(Gravity.CENTER);
        int side=w<dp(360)?dp(19):dp(25);
        setPadding(side,dp(9),side,dp(12));
        host.setGravity(Gravity.CENTER_HORIZONTAL);
        host.addView(this,new LayoutParams(w>dp(496)&&!landscape?dp(496):LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT,1));
        content=a.column(null);
        if(!landscape)addView(content,new LayoutParams(-1,-2,1));
        LinearLayout head=row(content);
        exitLarge=icon(head,"down","退出床头大按键",24,46,()->large(false));
        exitLarge.setBackground(a.press(0x20ffffff,23));exitLarge.color(MINT);
        mark=icon(head,"mark","",22,25,()->{});
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);mark.setClickable(false);mark.setFocusable(false);
        mark.color(MINT);
        brand=text(head,"Bedside",21,WHITE);brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLetterSpacing(-.035f);brand.setPadding(dp(8),0,0,0);
        brand.setHorizontallyScrolling(false);
        brand.setAutoSizeTextTypeUniformWithConfiguration(12,21,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        brand.setLayoutParams(new LayoutParams(0,-2,1));
        LinearLayout sleep=row(head);sleep.setGravity(Gravity.CENTER);
        sleep.setLayoutParams(new LayoutParams(-2,dp(48)));
        timer=icon(sleep,"timer","睡眠定时",23,46,panel::sleep);
        sleepTime=text(sleep,"",14,MINT);sleepTime.setPadding(0,0,dp(9),0);
        sleepTime.setTypeface(Typeface.DEFAULT_BOLD);sleepTime.setOnClickListener(v->panel.sleep());
        night=icon(head,"moon","夜间模式",22,48,()->{dim=!dim;mode("night",dim);appearance();});
        icon(head,"more","更多操作",23,46,panel::options);
        cover=new Sleeve(a,17);
        cover.setBackground(a.surface(0xff1f2a38));cover.setClipToOutline(true);
        cover.setElevation(dp(10));cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cover.setContentDescription("专辑封面，点按查找专辑，左右滑动切歌");
        cover.setOnClickListener(v->panel.albumSearch());
        cover.setOnLongClickListener(v->{panel.options();return true;});
        swipe();
        if(landscape){
            int edge=Math.min((int)(w*.38f),h-dp(92));
            LayoutParams p=new LayoutParams(edge,edge);p.rightMargin=dp(26);
            addView(cover,p);addView(content,new LayoutParams(0,-2,1));
        }else{
            gap(content,12,.85f);
            int edge=Math.min(Math.min(w,dp(496))-side*2,Math.max(dp(135),(int)(h*.43f)));
            LayoutParams p=new LayoutParams(edge,edge);p.gravity=Gravity.CENTER_HORIZONTAL;content.addView(cover,p);
        }
        gap(content,landscape?5:20,1.2f);
        LinearLayout meta=row(content);
        LinearLayout copy=a.column(meta);copy.setLayoutParams(new LayoutParams(0,-2,1));
        title=text(copy,"",w<dp(360)||landscape?26:30,WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);title.setLetterSpacing(-.032f);
        title.setSingleLine(false);title.setMaxLines(2);
        artist=text(copy,"",18,SOFT);artist.setPadding(0,dp(6),0,0);
        copy.setOnClickListener(v->panel.albumSearch());
        heart=icon(meta,"heart","收藏当前歌曲",28,48,panel::favorite);
        heart.setOnLongClickListener(v->{panel.openCollection();return true;});
        gap(content,landscape?0:4,.3f);
        seek=new Timeline(a);
        content.addView(seek,new LayoutParams(-1,dp(40)));
        LinearLayout times=row(content);
        left=text(times,"",13,SOFT);left.setLayoutParams(new LayoutParams(0,-2,1));
        right=text(times,"",13,SOFT);
        ((LayoutParams)times.getLayoutParams()).topMargin=-dp(7);
        scrub();
        gap(content,landscape?3:10,.55f);
        transport=row(content);transport.setGravity(Gravity.CENTER);
        shuffle=icon(transport,"shuffle","随机播放",22,48,()->panel.command("shuffle",!panel.current().optBoolean("shuffle"),null));
        prev=icon(transport,"back","上一首",36,64,()->control("previous"));
        toggle=icon(transport,"play","播放",38,76,()->control(a.remote.allowed("pause")?"pause":"play"));
        toggle.color(INK);
        next=icon(transport,"forward","下一首",36,64,()->control("next"));
        loop=icon(transport,"loop","列表循环",23,48,()->{
            String mode=panel.current().optString("loop");
            panel.command("loop","disabled".equals(mode)?"loop":"loop".equals(mode)?"loop_one":"disabled",null);
        });
        layoutKeys();
        gap(content,landscape?6:18,1.1f);
        View rule=new View(a);rule.setBackgroundColor(0x28ffffff);content.addView(rule,new LayoutParams(-1,1));
        LinearLayout foot=row(content);
        foot.setPadding(0,dp(7),0,0);
        LinearLayout target=row(foot);target.setLayoutParams(new LayoutParams(0,dp(48),1));
        target.setOnClickListener(v->panel.devices());
        target.setOnLongClickListener(v->{panel.openSignal();return true;});
        Icon headphone=icon(target,"headphones","",23,25,panel::devices);
        headphone.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);headphone.setClickable(false);headphone.setFocusable(false);
        headphone.color(MINT);
        output=text(target,"",15,MINT);output.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        output.setPadding(dp(8),0,0,0);output.setLayoutParams(new LayoutParams(-2,-2));
        library=icon(foot,"search","搜索曲库",23,49,()->panel.openLibrary(""));
        books=icon(foot,"books","我的音乐",24,49,panel::openCollection);
        queue=icon(foot,"queue","播放队列",25,49,panel::openQueue);
        artwork(null);
    }
    private void control(String op){
        if(a.remote!=null&&a.remote.allowed(op))a.remote.send(op);
    }
    void fit(int width,int height){
        if(width<=0||height<=0)return;
        LayoutParams lp=(LayoutParams)cover.getLayoutParams();
        int available=Math.min(width,dp(496))-getPaddingLeft()-getPaddingRight();
        boolean wrap=title.getPaint().measureText(title.getText().toString())>available-dp(48);
        int reserved=dp(317)+(wrap?2:1)*title.getLineHeight()+artist.getLineHeight()+
            left.getLineHeight()+(large?dp(24):0);
        int edge=landscape?Math.min((int)(width*.38f),height-dp(32)):
            Math.min(available,height-reserved);
        lp.width=lp.height=Math.max(dp(120),edge);
    }
    boolean large(){return large;}
    void large(boolean on){large=on;mode("large",large);layoutKeys();}
    private void layoutKeys(){
        mark.setVisibility(large?GONE:VISIBLE);
        exitLarge.setVisibility(large?VISIBLE:GONE);
        int height=landscape?62:large?100:76;
        boolean compact=getResources().getDisplayMetrics().widthPixels<dp(360);
        if(compact&&!large)height=66;
        for(Icon x:new Icon[]{shuffle,loop}){
            x.setVisibility(large?GONE:VISIBLE);
            x.setLayoutParams(new LayoutParams(dp(48),dp(height)));
        }
        for(Icon x:new Icon[]{prev,next,toggle}){
            boolean center=x==toggle;
            LayoutParams p=(center&&!large)?new LayoutParams(dp(height),dp(height)):new LayoutParams(0,dp(height),1);
            if(large){p.leftMargin=dp(3);p.rightMargin=dp(3);}
            x.setLayoutParams(p);
            x.size(large?48:center?38:compact?30:35);
            x.setBackground(a.press(center?WHITE:large?0x20ffffff:0,large?22:50));
        }
    }
    private void appearance(){
        WindowManager.LayoutParams p=a.getWindow().getAttributes();
        p.screenBrightness=dim?.08f:WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        a.getWindow().setAttributes(p);
        a.atmosphere(fog,dim);cover.setAlpha(dim?.53f:1f);
        night.setBackground(a.press(dim?0x38e9c899:0,24));
        night.color(dim?0xffffd59a:WHITE);night.setSelected(dim);
        night.setContentDescription(dim?"退出夜间模式":"夜间模式");
    }
    void artwork(Bitmap image){
        cover.setImageBitmap(image==null?a.mural():image);
        fog=0xff3c566c;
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
        appearance();
    }
    private void swipe(){
        cover.setOnTouchListener(new OnTouchListener(){
            float x,y;boolean moved;
            public boolean onTouch(View v,MotionEvent event){
                float dx=event.getX()-x,dy=event.getY()-y;
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:x=event.getX();y=event.getY();moved=false;break;
                    case MotionEvent.ACTION_MOVE:
                        if(Math.abs(dx)>dp(16)&&Math.abs(dx)>Math.abs(dy)*1.6f){
                            moved=true;v.cancelLongPress();v.setPressed(false);
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                            v.setTranslationX(Math.max(-dp(22),Math.min(dp(22),dx*.18f)));
                        }break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().translationX(0).setDuration(160).start();
                        if(moved&&event.getActionMasked()==MotionEvent.ACTION_UP&&Math.abs(dx)>dp(70)&&Math.abs(dx)>Math.abs(dy)*1.6f)
                            control(dx<0?"next":"previous");
                        if(moved){
                            MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
                            v.onTouchEvent(cancel);cancel.recycle();return true;
                        }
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
                if(user)left.setText(Panels.time(value));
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
        zone=z.optString("id");track=z.optString("track");
        title.setText(z.optString("title").isEmpty()?"暂无曲目":z.optString("title"));
        artist.setText(z.optString("artist").isEmpty()?z.optString("album"):z.optString("artist"));
        output.setText(Panels.outputs(z));
        ((View)output.getParent()).setContentDescription("选择播放设备，当前 "+output.getText());
        int length=z.optInt("length",-1),pos=z.optInt("position",-1);
        if(!dragging){
            seek.setMax(Math.max(1,length-1));seek.setProgress(Math.max(0,pos));
            left.setText(Panels.time(pos));right.setText(Panels.time(length));
        }
        boolean seekable=api>=3&&z.optBoolean("seekable");
        if(dragging&&(!seekable||!zone.equals(dragZone)||!track.equals(dragTrack))){
            dragTrack=null;dragging=false;
        }
        seek.setEnabled(seekable);
        boolean pause=service.allowed("pause");
        toggle.kind(pause?"pause":"play",pause?"暂停":"播放");
        toggle.setEnabled(pause||service.allowed("play"));
        prev.setEnabled(service.allowed("previous"));next.setEnabled(service.allowed("next"));
        boolean random=z.optBoolean("shuffle");
        shuffle.setEnabled(!z.isNull("shuffle"));shuffle.color(random?MINT:WHITE);
        shuffle.setSelected(random);shuffle.setContentDescription(random?"关闭随机":"开启随机");
        String mode=z.optString("loop");
        boolean repeat="loop".equals(mode)||"loop_one".equals(mode);
        loop.setEnabled(!z.isNull("loop"));loop.color(repeat?MINT:WHITE);
        loop.kind("loop_one".equals(mode)?"one":"loop","loop_one".equals(mode)?"关闭循环":"loop".equals(mode)?"单曲循环":"列表循环");
        timer.setEnabled(api>=3);
        String remaining=z.optInt("sleep")>0?Panels.time(z.optInt("sleep")):z.optInt("sleepTracks")>0?z.optInt("sleepTracks")+" 首":"";
        timer.color(remaining.isEmpty()?WHITE:MINT);
        brand.setVisibility(!remaining.isEmpty()&&getResources().getDisplayMetrics().widthPixels<dp(large?380:350)?INVISIBLE:VISIBLE);
        sleepTime.setText(remaining);sleepTime.setVisibility(remaining.isEmpty()?GONE:VISIBLE);
        queue.setEnabled(api>=3);library.setEnabled(api>=4);
        heart.setEnabled(!z.isNull("favorite")&&!z.optString("title").isEmpty());
        boolean saved=z.optBoolean("favorite");
        heart.kind(saved?"like":"heart",saved?"取消收藏":"收藏当前歌曲");heart.color(saved?MINT:WHITE);
        books.setEnabled(api>=6&&!z.isNull("favorite"));
    }
    private static final class Timeline extends SeekBar {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float unit;
        Timeline(MainActivity a){
            super(a);unit=getResources().getDisplayMetrics().density;
            setPadding(0,0,0,0);setContentDescription("播放进度");
            setThumb(null);setProgressDrawable(new ColorDrawable(Color.TRANSPARENT));setBackground(null);
        }
        @Override protected synchronized void onDraw(Canvas c){
            float r=unit*(isPressed()?4:2.25f),y=getHeight()/2f;
            float x=getWidth()*(getProgress()/(float)Math.max(1,getMax()));
            p.setColor(0x47ffffff);c.drawRoundRect(0,y-r,getWidth(),y+r,r,r,p);
            p.setColor(WHITE);c.drawRoundRect(0,y-r,x,y+r,r,r,p);
            float thumb=unit*(isPressed()?8:5);
            if(isEnabled())c.drawCircle(Math.max(thumb,Math.min(getWidth()-thumb,x)),y,thumb,p);
        }
    }
}
