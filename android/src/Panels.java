package local.bedside.remote;

import android.app.AlertDialog;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.concurrent.*;
import org.json.*;

// Native foreground controls. Slow artwork and browse requests never block
// the service's playback / lock-screen worker.
final class Panels {
    private static final int WHITE=0xfffaf7f4,ACCENT=0xffffbd89,MUTED=0xffc6bfba;
    private final MainActivity a;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ExecutorService images=Executors.newSingleThreadExecutor();
    private final ExecutorService thumbs=Executors.newFixedThreadPool(2);
    private final NowPlaying screen;
    private LinearLayout body;
    private android.app.Dialog dialog;
    private String zone="";
    private Bitmap displayed;
    private volatile String previewKey="";
    private int previewEpoch;
    private volatile int generation;
    private boolean busy;
    private boolean recent;
    private String category="albums",lastSearch="";
    private String pendingSearch;
    private Runnable refreshSheet;
    private QueueView queueView;
    private void clearSheet(){
        refreshSheet=null;
        if(queueView!=null){queueView.stop();queueView=null;}
    }

    Panels(MainActivity activity,LinearLayout player){
        a=activity;
        screen=new NowPlaying(a,this,player);
    }
    void viewport(int width,int height){screen.fit(width,height);}
    private LinearLayout card(){
        LinearLayout card=a.column(body);
        card.setBackground(a.surface(0x12ffffff));
        card.setPadding(a.dp(16),a.dp(10),a.dp(16),a.dp(10));
        ((LinearLayout.LayoutParams)card.getLayoutParams()).topMargin=a.dp(8);
        return card;
    }
    private TextView compact(LinearLayout parent,String value,int size,int color){
        TextView text=a.label(parent,value,size,color);
        text.setPadding(0,a.dp(3),0,a.dp(3));
        return text;
    }
    void options(){
        panel("播放详情");
        TextView status=compact(body,"",13,ACCENT);
        LinearLayout summary=row(body);summary.setGravity(Gravity.CENTER_VERTICAL);
        summary.setPadding(0,a.dp(12),0,a.dp(12));
        Sleeve mini=new Sleeve(a,11);
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(a.dp(76),a.dp(76));bounds.rightMargin=a.dp(15);
        summary.addView(mini,bounds);
        LinearLayout copy=a.column(summary);copy.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        TextView track=compact(copy,"",21,WHITE);track.setTypeface(Typeface.DEFAULT_BOLD);
        TextView artist=compact(copy,"",14,MUTED);
        TextView output=compact(copy,"",14,ACCENT);
        summary.setOnClickListener(v->devices());
        LinearLayout tools=row(body);
        Button album=small(tools,"查找专辑",this::albumSearch);
        Button saved=small(tools,"我的音乐",this::openCollection);
        if(a.remote.api>=5)line(body,"信号路径","查看音频规格与处理步骤",this::openSignal);
        line(body,screen.large()?"退出床头大按键":"床头大按键","放大切歌区域，收起随机和循环",()->{screen.large(!screen.large());close();});
        line(body,"断开遥控","电脑继续播放",()->{close();a.remote.disconnect("已断开遥控");}).setTextColor(0xffffab9f);
        refreshSheet=()->{
            JSONObject z=current();
            mini.setImageBitmap(a.remote.artwork()==null?a.mural():a.remote.artwork());
            status.setText("已连接   ·   Roon "+a.remote.version+"   ·   "+state(z));
            track.setText(z.optString("title").isEmpty()?"暂无曲目":z.optString("title"));
            artist.setText(join(z.optString("artist"),z.optString("album")));
            output.setText(z.optString("name")+"   →   "+outputs(z));
            album.setEnabled(a.remote.api>=4&&!z.optString("album").isEmpty());
            saved.setEnabled(a.remote.api>=6&&!z.isNull("favorite"));
        };
        refreshSheet.run();
    }
    private static String join(String left,String right){
        return left.isEmpty()?right:right.isEmpty()?left:left+" · "+right;
    }
    JSONObject current(){
        JSONObject z=a.remote==null?null:a.remote.current();
        return z==null?new JSONObject():z;
    }
    static String time(int seconds){
        if(seconds<0)return "–:––";
        if(seconds>=3600)return String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60);
        return String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
    }
    static String outputs(JSONObject z){
        JSONArray names=z.optJSONArray("outputs");
        if(names==null||names.length()==0)return z.optString("name");
        StringBuilder value=new StringBuilder();
        for(int i=0;i<names.length();i++){if(i>0)value.append(" + ");value.append(names.optString(i));}
        return value.toString();
    }
    private static String state(JSONObject z){
        switch(z.optString("state")){
            case "playing":return "播放中";
            case "paused":return "已暂停";
            case "loading":return "加载中";
            default:return "已停止";
        }
    }
    void update(JSONObject z){
        String next=z==null?"":z.optString("id");
        if(!next.equals(zone)){close();zone=next;}
        screen.update(z);
        if(z!=null&&refreshSheet!=null)refreshSheet.run();
        if(z==null){previewKey="";return;}
        previewNext(z);
        Bitmap art=a.remote.artwork();
        if(art!=displayed){displayed=art;screen.artwork(art);}
        if(pendingSearch!=null&&"ready".equals(a.remote.libraryStatus)&&!busy&&dialog!=null){
            String query=pendingSearch;pendingSearch=null;startSearch(query);
        }
    }
    // A single, read-only snapshot on track/queue changes. Opening the queue owns live polling.
    private void previewNext(JSONObject z){
        String id=zone, key=id+"|"+z.optString("track")+"|"+z.optString("title")+"|"+z.optString("queueCount")
            +"|"+z.optString("shuffle")+"|"+z.optString("loop");
        if(key.equals(previewKey))return;
        previewKey=key;
        int epoch=++previewEpoch;
        screen.preview("","");
        if(a.remote.api<3||queueView!=null||z.optString("title").isEmpty()
            ||z.optBoolean("shuffle")||"loop_one".equals(z.optString("loop")))return;
        Bridge client=a.remote.connection();
        thumbs.execute(()->{
            try{
                if(!key.equals(previewKey))return;
                JSONArray items=new JSONObject(client.queue(id)).optJSONArray("items");
                a.runOnUiThread(()->{
                    if(epoch==previewEpoch&&key.equals(previewKey)&&a.remote!=null&&client==a.remote.connection())
                        showNext(items);
                });
            }catch(Exception ignored){}
        });
    }
    private void showNext(JSONArray items){
        JSONObject z=current();
        JSONObject first=items==null?null:items.optJSONObject(0);
        JSONObject next=items==null?null:items.optJSONObject(1);
        if(first==null||next==null||z.optBoolean("shuffle")||"loop_one".equals(z.optString("loop"))
            ||!z.optString("title").equals(first.optString("title"))
            ||!z.optString("artist").equals(first.optString("artist")))screen.preview("","");
        else screen.preview(next.optString("title"),next.optString("artist"));
    }
    private void loadArt(ImageView target,String key){
        final Bridge bridge=a.remote.connection();
        final int page=generation;
        images.execute(()->{
            try{
                byte[] data=bridge.cover(key);
                BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(data,0,data.length,opt);
                if(opt.outWidth<1||opt.outHeight<1||opt.outWidth>1600||opt.outHeight>1600)return;
                Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length);
                a.runOnUiThread(()->{
                    if(bitmap==null||a.remote==null||bridge!=a.remote.connection())return;
                    if(page!=generation)return;
                    target.setImageBitmap(bitmap);target.setVisibility(View.VISIBLE);
                });
            }catch(Exception ignored){}
        });
    }
    void hide(){close();previewKey="";previewEpoch++;screen.update(null);}
    void destroy(){clearSheet();io.shutdownNow();images.shutdownNow();thumbs.shutdownNow();}
    private LinearLayout albumRow(String title,String rev,int index,boolean available){
        LinearLayout row=row(body);row.setGravity(Gravity.CENTER_VERTICAL);
        final int page=generation;
        final Bridge source=a.remote.connection();
        Runnable load=()->{
            if(generation!=page||source==null||thumbs.isShutdown())return;
            thumbs.execute(()->{
                if(generation!=page)return;
                try{
                    byte[] bytes=source.thumbnail(rev,index);
                    BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                    if(bounds.outWidth>512||bounds.outHeight>512||bounds.outWidth<1||bounds.outHeight<1)return;
                    Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                    a.runOnUiThread(()->{
                        if(page==generation&&bitmap!=null)((ImageView)row.getChildAt(0)).setImageBitmap(bitmap);
                    });
                }catch(Exception ignored){}
            });
        };
        Sleeve tile=new Sleeve(a,7,title,available?load:null);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(a.dp(52),a.dp(52));lp.rightMargin=a.dp(14);
        row.addView(tile,lp);row.setMinimumHeight(a.dp(70));return row;
    }
    void toast(String text){Toast.makeText(a,text,Toast.LENGTH_SHORT).show();}
    private void close(){
        clearSheet();generation++;pendingSearch=null;busy=false;
        if(dialog!=null)dialog.dismiss();
        dialog=null;
    }
    private void panel(String title){
        close();
        android.app.Dialog opened=new android.app.Dialog(a,android.R.style.Theme_Material_Dialog_NoActionBar);
        dialog=opened;
        int height=(int)(a.getResources().getDisplayMetrics().heightPixels*.85);
        LinearLayout sheet=new LinearLayout(a){
            @Override protected void onMeasure(int w,int h){
                super.onMeasure(w,MeasureSpec.makeMeasureSpec(Math.min(height,MeasureSpec.getSize(h)),MeasureSpec.AT_MOST));
            }
        };
        sheet.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable bg=a.surface(0xff1a1919);
        float r=a.dp(26);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});sheet.setBackground(bg);
        sheet.setPadding(a.dp(22),a.dp(10),a.dp(22),a.dp(18));
        View handle=new View(a);handle.setBackground(a.surface(0x50ffffff));
        LinearLayout.LayoutParams grip=new LinearLayout.LayoutParams(a.dp(38),a.dp(4));grip.gravity=Gravity.CENTER_HORIZONTAL;
        sheet.addView(handle,grip);
        LinearLayout head=row(sheet);head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(0,a.dp(8),0,a.dp(8));
        TextView heading=a.label(head,title,23,WHITE);heading.setLetterSpacing(-.025f);heading.setMaxLines(2);heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        Icon done=new Icon(a,"close","关闭",22,this::close);
        done.setBackground(a.press(0x13ffffff,25));head.addView(done,a.dp(46),a.dp(46));
        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);
        body=a.column(null);scroll.addView(body);sheet.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        View.OnTouchListener dismissDrag=new View.OnTouchListener(){
            float start;
            public boolean onTouch(View v,MotionEvent event){
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:start=event.getRawY();return true;
                    case MotionEvent.ACTION_MOVE:sheet.setTranslationY(Math.max(0,event.getRawY()-start));return true;
                    case MotionEvent.ACTION_UP:
                        if(sheet.getTranslationY()>a.dp(72)){close();return true;}
                    case MotionEvent.ACTION_CANCEL:sheet.animate().translationY(0).setDuration(150).start();return true;
                    default:return false;
                }
            }
        };
        head.setOnTouchListener(dismissDrag);sheet.setOnTouchListener(dismissDrag);
        opened.setContentView(sheet);
        Window win=opened.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        win.setGravity(Gravity.BOTTOM);win.setDimAmount(.54f);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        win.setLayout(Math.min(a.dp(520),a.getResources().getDisplayMetrics().widthPixels),WindowManager.LayoutParams.WRAP_CONTENT);
        opened.setCanceledOnTouchOutside(true);
        opened.setOnDismissListener(d->{if(dialog==opened){clearSheet();dialog=null;generation++;pendingSearch=null;busy=false;}});
        win.setWindowAnimations(android.R.style.Animation_InputMethod);
        opened.show();
    }
    private LinearLayout row(LinearLayout parent){
        LinearLayout row=a.column(parent);row.setOrientation(LinearLayout.HORIZONTAL);return row;
    }
    private Button small(LinearLayout parent,String text,Runnable click){
        Button b=a.button(parent,text,false,v->click.run());b.setTextSize(15);
        b.getLayoutParams().height=a.dp(49);return b;
    }
    private Button line(LinearLayout parent,String title,String sub,Runnable click){
        Button b=small(parent,"",click);
        SpannableStringBuilder text=new SpannableStringBuilder(title);
        if(!sub.isEmpty()){
            text.append("\n");int start=text.length();text.append(sub);
            text.setSpan(new android.text.style.ForegroundColorSpan(MUTED),start,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new android.text.style.RelativeSizeSpan(.83f),start,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        b.setText(text);b.setTextSize(17);b.setLineSpacing(a.dp(3),1);
        b.setBackground(a.press(Color.TRANSPARENT,14));b.setEllipsize(TextUtils.TruncateAt.END);
        ((LinearLayout.LayoutParams)b.getLayoutParams()).topMargin=a.dp(2);
        b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);b.setMaxLines(3);
        b.setPadding(0,a.dp(10),0,a.dp(10));b.setMinHeight(a.dp(54));
        b.getLayoutParams().height=ViewGroup.LayoutParams.WRAP_CONTENT;return b;
    }
    private TextView note(String value){return a.label(body,value,15,MUTED);}
    private EditText field(String hint,boolean number){
        EditText e=new EditText(a);e.setSingleLine();e.setHint(hint);e.setTextSize(16);
        e.setBackground(a.surface(0x12ffffff));e.setPadding(a.dp(14),0,a.dp(14),0);
        e.setHintTextColor(MUTED);e.setTextColor(WHITE);e.setContentDescription(hint);
        e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if(number)e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,a.dp(50));lp.topMargin=a.dp(10);body.addView(e,lp);return e;
    }
    private EditText inlineField(String hint,boolean number){
        LinearLayout target=row(body);
        EditText e=field(hint,number);
        body.removeView(e);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,a.dp(49),1);
        params.setMargins(0,a.dp(12),a.dp(8),0);target.addView(e,params);
        return e;
    }
    private Button submit(EditText input,String label,Runnable click){
        LinearLayout target=(LinearLayout)input.getParent();
        Button button=small(target,label,click);
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)button.getLayoutParams();
        lp.weight=0;lp.width=a.dp(86);lp.rightMargin=0;
        button.setTextColor(ACCENT);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        input.setOnEditorActionListener((v,id,event)->{click.run();return true;});
        return button;
    }
    private void highlight(Button b,boolean on){
        b.setSelected(on);b.setTextColor(on?0xff231810:WHITE);
        b.setBackground(a.press(on?ACCENT:0x13ffffff,24));
    }
    private static JSONObject data(Object... args){
        JSONObject j=new JSONObject();
        try{for(int i=0;i<args.length;i+=2)j.put((String)args[i],args[i+1]);}
        catch(JSONException e){throw new IllegalArgumentException(e);}
        return j;
    }
    interface Request {String call(Bridge bridge) throws Exception;}
    interface Result {void accept(JSONObject value);}
    private void run(Request task,Result done){
        if(busy||a.remote==null||!a.remote.fresh()){toast("正在等待电脑，请稍后再试");return;}
        final RemoteService service=a.remote;
        final Bridge client=service.connection();
        final int id=generation;
        final String target=zone;
        busy=true;
        io.execute(()->{
            try{
                if(!target.equals(service.selected)||client!=service.connection())throw new java.io.IOException();
                JSONObject result=new JSONObject(task.call(client));
                a.runOnUiThread(()->{
                    if(generation!=id||service!=a.remote||!target.equals(zone))return;
                    busy=false;done.accept(result);
                });
            }catch(Exception error){
                int code=error instanceof Bridge.Failure?((Bridge.Failure)error).code:0;
                a.runOnUiThread(()->{
                    if(id!=generation||service!=a.remote)return;
                    busy=false;toast(code==429?"操作太快，请稍后再试":code==409?"内容已变更，请重新打开":"未收到确认，请核对状态");
                    service.reload();
                });
            }
        });
    }
    void command(String action,Object value,String track){
        String payload=data("id",zone,"action",action,"value",value,"track",track).toString();
        run(b->b.command(payload),r->{close();a.remote.reload();toast("已提交");});
    }
    void devices(){
        panel("播放设备");
        note("选择控制目标，电脑不会自动切换输出或转移队列。");
        JSONArray zones=a.remote.zones;
        for(int i=0;i<zones.length();i++){
            JSONObject z=zones.optJSONObject(i);if(z==null)continue;
            String id=z.optString("id");
            Button b=line(body,(zone.equals(id)?"✓  ":"")+z.optString("name")+" · "+state(z),
                outputs(z)+"   "+z.optString("title"),()->{
                    close();a.remote.choose(id);
                });
            if(zone.equals(id))b.setTextColor(ACCENT);
        }
    }
    private EditText clockField(LinearLayout parent,String label,int value){
        EditText e=field(label,true);body.removeView(e);
        e.setSelectAllOnFocus(true);e.setText(String.valueOf(value));e.setTextSize(22);
        e.setGravity(Gravity.CENTER);e.setPadding(0,0,0,0);
        parent.addView(e,new LinearLayout.LayoutParams(0,a.dp(54),1));
        compact(parent,label,15,MUTED).setPadding(a.dp(8),0,a.dp(12),0);
        return e;
    }
    private void customTimer(int limit){
        a.label(body,"自定义时长",16,WHITE);
        LinearLayout clock=row(body);clock.setGravity(Gravity.CENTER_VERTICAL);
        int last=Math.min(limit,a.getPreferences(0).getInt("sleepMinutes",20));
        EditText h=clockField(clock,"小时",last/60),m=clockField(clock,"分钟",last%60);
        TextView error=compact(body,"",14,0xffffb5ad);error.setVisibility(View.GONE);
        Runnable apply=()->{
            int total=TimerInput.total(h.getText().toString(),m.getText().toString(),limit);
            if(total<1){
                error.setText("总时长 1–"+limit+" 分钟，分钟栏请填 0–59。");error.setVisibility(View.VISIBLE);return;
            }
            String payload=data("id",zone,"action","sleep","value",total).toString();
            run(b->b.command(payload),r->{
                a.getPreferences(0).edit().putInt("sleepMinutes",total).apply();
                close();a.remote.reload();toast("已设置 "+total+" 分钟后暂停");
            });
        };
        h.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        m.setId(View.generateViewId());h.setNextFocusForwardId(m.getId());h.setNextFocusDownId(m.getId());
        h.setOnEditorActionListener((v,id,e)->{
            if(e==null||e.getAction()==KeyEvent.ACTION_UP){m.requestFocus();m.selectAll();}
            return true;
        });
        m.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        m.setOnEditorActionListener((v,id,e)->{
            if(e==null||e.getAction()==KeyEvent.ACTION_UP)apply.run();
            return true;
        });
        Button start=small(clock,"开始",apply);
        start.setLayoutParams(new LinearLayout.LayoutParams(a.dp(72),a.dp(52)));highlight(start,true);
    }
    void sleep(){
        panel("睡眠定时");
        RemoteService service=a.remote;
        String track=current().optString("track");
        TextView info=compact(body,"",15,ACCENT);
        Button cancel=small(body,"取消当前定时",()->command("sleep",0,null));
        cancel.setTextColor(0xffffb5ad);
        a.label(body,"常用时长  ·  分钟",16,WHITE);
        LinearLayout presets=row(body);
        JSONArray choices=service.durations;
        if(choices==null||choices.length()==0){
            choices=new JSONArray();
            for(int n:new int[]{15,30,45,60,90})choices.put(n);
        }
        for(int i=0;i<Math.min(choices.length(),5);i++){
            int minutes=choices.optInt(i);
            if(minutes<1||minutes>720)continue;
            Button preset=small(presets,String.valueOf(minutes),()->command("sleep",minutes,null));
            preset.setContentDescription(minutes+" 分钟后暂停");highlight(preset,false);
        }
        if(service.maxMinutes>0)customTimer(service.maxMinutes);
        Runnable update=()->{
            JSONObject z=current();
            boolean timed=z.optInt("sleep")>0,byCount=z.optInt("sleepTracks")>0;
            String left=timed?time(z.optInt("sleep"))+" 后暂停":byCount?"还剩 "+z.optInt("sleepTracks")+" 首":"锁屏后继续计时";
            info.setText(outputs(z)+"  ·  "+left);
            cancel.setVisibility(timed||byCount?View.VISIBLE:View.GONE);
        };
        refreshSheet=update;
        if(service.maxTracks>0){
            a.label(body,"按歌曲",16,WHITE);
            Button end=small(body,"本首播完暂停",()->command("sleepTracks",1,track));
            EditText count=inlineField("1–"+service.maxTracks+" 首，含本首",true);
            Button submit=submit(count,"按首数",()->{
                String raw=count.getText().toString();
                if(!raw.matches("[1-9][0-9]?")||Integer.parseInt(raw)>service.maxTracks){
                    count.setError("请输入 1–"+service.maxTracks);return;
                }
                command("sleepTracks",Integer.parseInt(raw),track);
            });
            TextView help=note("");
            refreshSheet=()->{
                update.run();JSONObject z=current();
                boolean same=track.equals(z.optString("track"));
                boolean enabled=same&&z.optBoolean("canCount");
                end.setEnabled(enabled);count.setEnabled(enabled);submit.setEnabled(enabled);
                help.setText(!same?"已换曲，请重新打开定时器。":enabled?"手动切歌或拖动进度会取消计数，换曲后可能听到下一首开头。":"需要有播放进度和时长的曲目。");
            };
        }
        refreshSheet.run();
    }
    void openSignal(){
        String id=zone;
        run(b->b.signal(id),r->{
            panel("信号路径");
            JSONObject p=r.optJSONObject("path");
            if(p==null){note("没有匹配这台设备的记录，请在 Roon 查看当前信号路径。");return;}
            LinearLayout source=card();
            compact(source,join(outputs(current()),p.optString("quality")),14,ACCENT);
            compact(source,p.optString("rate")+"   /   "+p.optInt("bits")+" bit",26,WHITE).setLetterSpacing(-.025f);
            compact(source,p.optString("format")+"    ·    "+p.optInt("channels")+" 声道",15,MUTED);
            JSONArray steps=p.optJSONArray("stages");
            for(int i=0;steps!=null&&i<steps.length();i++){
                JSONObject step=steps.optJSONObject(i);if(step==null)continue;
                LinearLayout stage=row(body);stage.setGravity(Gravity.CENTER_VERTICAL);
                final boolean first=i==0,last=i==steps.length()-1;
                View node=new View(a){
                    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
                    @Override protected void onDraw(Canvas c){
                        float x=a.dp(14),y=getHeight()/2f;
                        ink.setStrokeWidth(a.dp(1));ink.setColor(0x55ffbe92);
                        c.drawLine(x,first?y:0,x,last?y:getHeight(),ink);
                        ink.setColor(0xff1a1919);c.drawCircle(x,y,a.dp(7),ink);
                        ink.setColor(ACCENT);c.drawCircle(x,y,a.dp(4),ink);
                        if(!last){ink.setColor(0xff1a1919);c.drawCircle(x,y,a.dp(2),ink);}
                    }
                };
                stage.addView(node,new LinearLayout.LayoutParams(a.dp(38),-1));
                TextView name=a.label(stage,step.optString("name"),17,WHITE);name.setPadding(0,a.dp(15),0,a.dp(15));
                name.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
                TextView detail=compact(stage,step.optString("detail"),14,MUTED);
                detail.setMaxWidth(a.dp(155));detail.setGravity(Gravity.END);
            }
            note("记录于 "+p.optString("at")+"，可能来自上一首。位深以 Roon 记录为准。");
            small(body,"播放详情",this::options);
        });
    }
    void openQueue(){
        previewEpoch++;
        panel("播放队列");
        queueView=new QueueView();
        refreshSheet=queueView::update;
        queueView.update();queueView.run();
    }
    // The sheet owns its polling task. Never replay a command on a read retry.
    private final class QueueView implements Runnable {
        final String id=zone;
        final Bridge client=a.remote.connection();
        final int page=generation;
        final TextView summary=note("");
        final Switch radio=new Switch(a);
        final EditText filter;
        final LinearLayout rows;
        final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
        JSONArray items;
        String message="正在读取队列…",currentTrack="";
        QueueView(){
            radio.setText("Roon Radio 续播");radio.setTextSize(16);radio.setTextColor(WHITE);
            radio.setOnClickListener(v->{
                boolean old=current().optBoolean("radio");radio.setChecked(old);
                String payload=data("id",id,"action","radio","value",!old).toString();
                Panels.this.run(b->b.command(payload),r->{a.remote.reload();toast(old?"已关闭续播":"已开启续播");});
            });
            body.addView(radio,new LinearLayout.LayoutParams(-1,a.dp(48)));
            filter=field("在队列中搜索",false);
            rows=a.column(body);
            filter.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(Editable s){render();}
            });
            render();
        }
        void stop(){main.removeCallbacks(this);}
        boolean visible(){
            return page==generation&&queueView==this&&a.remote!=null&&client==a.remote.connection()
                &&id.equals(a.remote.selected)&&dialog!=null&&dialog.isShowing();
        }
        public void run(){
            if(!visible())return;
            io.execute(()->{
                JSONArray result=null;
                try{if(page==generation)result=new JSONObject(client.queue(id)).optJSONArray("items");}
                catch(Exception ignored){}
                JSONArray next=result;
                main.post(()->{
                    if(!visible())return;
                    if(next==null||items==null||!next.toString().equals(items.toString())){
                        items=next;message="暂时无法读取队列，5 秒后重试";render();
                    }
                    showNext(items);update();main.postDelayed(this,5000);
                });
            });
        }
        void update(){
            JSONObject z=current();
            int n=items==null?0:items.length(),count=z.optInt("queueCount",n);
            String total=n==100&&z.isNull("queueCount")?"前 100 首":count+" 首"+(count>n&&n==100?"（显示前 100 首）":"");
            summary.setText(outputs(z)+"  ·  "+total+(!z.isNull("queueSeconds")?"  ·  剩余 "+time(z.optInt("queueSeconds")):""));
            radio.setVisibility(z.isNull("radio")?View.GONE:View.VISIBLE);
            boolean on=z.optBoolean("radio");
            radio.setChecked(on);radio.setEnabled(!busy);
            radio.setThumbTintList(android.content.res.ColorStateList.valueOf(on?ACCENT:MUTED));
            radio.setTrackTintList(android.content.res.ColorStateList.valueOf(on?0xff85522d:0xff464a54));
            if(!currentTrack.equals(z.optString("track"))){currentTrack=z.optString("track");render();}
        }
        void render(){
            rows.removeAllViews();
            if(items==null){a.label(rows,message,16,MUTED);return;}
            JSONObject z=current();
            String q=filter.getText().toString().trim().toLowerCase(Locale.ROOT);
            for(int i=0;i<items.length();i++){
                JSONObject item=items.optJSONObject(i);if(item==null||item.isNull("id"))continue;
                String title=item.optString("title"),artist=item.optString("artist");
                if(title.isEmpty())title="未知曲目";
                if(!(title+" "+artist).toLowerCase(Locale.ROOT).contains(q))continue;
                long key=item.optLong("id");
                boolean now=i==0&&title.equals(z.optString("title"))&&artist.equals(z.optString("artist"));
                LinearLayout itemRow=row(rows);itemRow.setGravity(Gravity.CENTER_VERTICAL);
                if(now){
                    Icon mark=new Icon(a,"mark","正在播放",19,()->{});
                    mark.color(ACCENT);mark.setClickable(false);itemRow.addView(mark,new LinearLayout.LayoutParams(a.dp(32),a.dp(48)));
                }else{
                    TextView num=a.label(itemRow,String.valueOf(i+1),14,MUTED);
                    num.setWidth(a.dp(32));
                }
                Button button=line(itemRow,title,artist,()->command("playFrom",key,null));
                TextView duration=a.label(itemRow,time(item.optInt("length",-1)),14,now?ACCENT:MUTED);
                duration.setMinWidth(a.dp(40));duration.setGravity(Gravity.END);
                if(now){button.setTextColor(ACCENT);button.setEnabled(false);}
                else itemRow.setOnClickListener(v->button.performClick());
            }
            if(rows.getChildCount()==0)a.label(rows,items.length()==0?"播放队列为空":"没有匹配的曲目",16,MUTED);
        }
    }
    void favorite(){
        JSONObject z=current();
        changeCollection(data("id",zone,"op","favorite","value",!z.optBoolean("favorite"),"track",z.optString("track")),false);
    }
    private void changeCollection(JSONObject data,boolean reopen){
        run(b->b.collection(data.toString()),r->{
            a.remote.reload();
            if(reopen)openCollection();else toast(data.optBoolean("value")?"已收藏到电脑":"已取消收藏");
        });
    }
    void openCollection(){
        run(b->b.collection(null),this::showCollection);
    }
    private void showCollection(JSONObject r){
            panel("我的音乐");
            LinearLayout tabs=row(body);
            boolean record=r.optBoolean("record");
            LinearLayout options=row(body);
            small(options,record?"停止记录":"记录所有区",()->changeCollection(data("id",zone,"op","record","value",!record),true));
            Button clear=small(options,"清空最近",()->new AlertDialog.Builder(a).setMessage("清空电脑上的全部最近播放？收藏会保留。")
                .setPositiveButton("清空",(d,n)->changeCollection(data("id",zone,"op","clear"),true))
                .setNegativeButton("取消",null).show());
            TextView info=note("");
            LinearLayout rows=a.column(body);
            Runnable render=()->{
                highlight((Button)tabs.getChildAt(0),!recent);highlight((Button)tabs.getChildAt(1),recent);
                options.setVisibility(recent?View.VISIBLE:View.GONE);
                JSONArray list=r.optJSONArray(recent?"recent":"favorites");
                int n=list==null?0:list.length();
                clear.setEnabled(n>0);
                info.setText(n+" 首   ·   "+(recent?"记录对已配对的设备可见":"点歌名查找，长按可移除"));
                renderCollection(rows,list,!recent);
            };
            small(tabs,"收藏",()->{recent=false;render.run();});
            small(tabs,"最近播放",()->{
                if(recent)return;
                recent=true;render.run();
                run(b->b.collection(null),fresh->{
                    if(recent&&!fresh.toString().equals(r.toString()))showCollection(fresh);
                });
            });
            render.run();
    }
    private void renderCollection(LinearLayout rows,JSONArray list,boolean favorites){
        rows.removeAllViews();
        if(list==null||list.length()==0){a.label(rows,"这里还没有歌曲",16,MUTED);return;}
        for(int i=0;i<list.length();i++){
            JSONObject item=list.optJSONObject(i);if(item==null)continue;
            String title=item.optString("title");
            LinearLayout entry=row(rows);entry.setGravity(Gravity.CENTER_VERTICAL);
            Button b=line(entry,title,join(item.optString("artist"),item.optString("album")),()->openLibrary(title));
            if(favorites)b.setOnLongClickListener(v->{
                new AlertDialog.Builder(a).setMessage("移除收藏「"+title+"」？")
                    .setPositiveButton("移除",(d,n)->changeCollection(data("id",zone,"op","remove","value",item.optString("id")),true))
                    .setNegativeButton("取消",null).show();
                return true;
            });
            if(favorites){
                Icon remove=new Icon(a,"like","移除收藏 "+title,21,b::performLongClick);
                remove.color(ACCENT);entry.addView(remove,a.dp(48),a.dp(48));
            }
        }
    }

    void albumSearch(){
        String name=current().optString("album");
        if(a.remote!=null&&a.remote.api>=4&&!name.isEmpty())openLibrary(name);
    }
    void openLibrary(String query){
        String id=zone;
        run(b->b.library(data("id",id,"op","connect").toString()),r->{
            if("ready".equals(r.optString("status"))){startSearch(query);return;}
            panel("连接曲库");pendingSearch=query;
            note("请在电脑 Roon 的设置 → 扩展中启用 Bedside Library。授权后自动读取。");
            small(body,"重新连接",()->openLibrary(query));
        });
    }
    private void startSearch(String query){
        if(query.length()>100)query=query.substring(0,100);
        browse(data("op","start","category",query.isEmpty()?"albums":"search","query",query));
    }
    private void browse(JSONObject input){
        try{input.put("id",zone);}catch(JSONException ex){return;}
        run(b->b.library(input.toString()),page->{
            if("start".equals(input.optString("op"))){category=input.optString("category");lastSearch=input.optString("query");}
            showLibrary(page);
        });
    }
    private void showLibrary(JSONObject page){
            if(page.has("added")){previewKey="";close();toast("next".equals(page.optString("added"))?"已安排下一首":"已加到队尾");return;}
            panel(page.optBoolean("back")?page.optString("title","音乐资料库"):"音乐资料库");
            String rev=page.optString("revision");
            if(!page.optBoolean("actions")&&!page.optBoolean("back")){
                EditText search=inlineField("歌曲、艺人、专辑",false);
                search.setText(lastSearch);
                search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
                Runnable submit=()->{
                    String q=search.getText().toString().trim();if(!q.isEmpty())startSearch(q);
                };
                submit(search,"搜索",submit);
                search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
                HorizontalScrollView filter=new HorizontalScrollView(a);filter.setHorizontalScrollBarEnabled(false);
                LinearLayout rail=row(body);body.removeView(rail);filter.addView(rail);body.addView(filter);
                String[] labels={"专辑","艺人","歌单","流派","作曲家"},types={"albums","artists","playlists","genres","composers"};
                for(int i=0;i<labels.length;i++){
                    String type=types[i];
                    Button chip=small(rail,labels[i],()->browse(data("op","start","category",type)));
                    chip.setMinWidth(0);chip.setMinimumWidth(0);chip.setPadding(a.dp(15),0,a.dp(15),0);
                    LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)chip.getLayoutParams();
                    lp.weight=0;lp.width=-2;lp.height=a.dp(45);lp.bottomMargin=a.dp(9);
                    highlight(chip,type.equals(category));
                    if(type.equals(category))chip.post(()->filter.scrollTo(chip.getRight()-filter.getWidth(),0));
                }
            }
            if(page.optBoolean("back"))small(body,"‹  返回上一级",()->browse(data("op","back","revision",rev)));
            if(page.optBoolean("album")){
                String name=page.optString("title");
                small(body,"查找同名版本",()->startSearch(name));
            }
            String key=page.optString("art");
            if(!key.isEmpty()){
                ImageView img=new ImageView(a);img.setVisibility(View.GONE);
                body.addView(img,new LinearLayout.LayoutParams(-1,a.dp(136)));loadArt(img,key);
            }
            if(!page.optString("subtitle").isEmpty())a.label(body,page.optString("subtitle"),17,ACCENT);
            JSONArray headings=page.optJSONArray("headings");
            if(headings!=null)for(int i=0;i<Math.min(3,headings.length());i++)note(headings.optString(i));
            JSONArray rows=page.optJSONArray("rows");
            if(rows==null||rows.length()==0)note("本页没有可操作的内容");
            for(int i=0;rows!=null&&i<rows.length();i++){
                JSONObject item=rows.optJSONObject(i);if(item==null)continue;
                String action=item.optString("action");
                int index=item.optInt("index");
                if("open".equals(action)){
                    boolean albumRoot=!page.optBoolean("back")&&category.equals("albums");
                    LinearLayout parent=albumRoot?albumRow(item.optString("title"),rev,index,item.optBoolean("thumbnail")):body;
                    Button open=line(parent,item.optString("title"),item.optString("subtitle"),
                        ()->browse(data("op","open","revision",rev,"index",index)));
                    if(albumRoot)parent.setOnClickListener(v->open.performClick());
                }else if("next".equals(action)||"end".equals(action)){
                    small(body,"next".equals(action)?"下一首播放":"加到队尾",
                        ()->browse(data("op","enqueue","revision",rev,"index",index,"position",action)));
                }
            }
            LinearLayout pages=row(body);
            if(page.optInt("offset")>0)small(pages,"上一页",()->browse(data("op","previous","revision",rev)));
            if(page.optBoolean("more"))small(pages,"下一页",()->browse(data("op","forward","revision",rev)));
    }
}
