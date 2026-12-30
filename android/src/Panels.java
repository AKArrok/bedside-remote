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
    private static final int WHITE=0xfff6f7fa,MINT=0xffa1e7c2,MUTED=0xffbdc9d4;
    private final MainActivity a;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ExecutorService images=Executors.newSingleThreadExecutor();
    private final ExecutorService thumbs=Executors.newFixedThreadPool(2);
    private final NowPlaying screen;
    private final ImageView cover;
    private LinearLayout body;
    private android.app.Dialog dialog;
    private String zone="",art="";
    private volatile int generation;
    private boolean busy;
    private boolean recent;
    private String category="albums",lastSearch="";
    private String pendingSearch;
    private String timerTrack;

    Panels(MainActivity activity,LinearLayout player){
        a=activity;
        screen=new NowPlaying(a,this,player);cover=screen.cover;
    }
    void viewport(int width,int height){screen.fit(width,height);}
    void options(){
        panel("播放选项");
        JSONObject z=current();
        if(!z.optString("album").isEmpty()&&a.remote.api>=4)
            line(body,"查看专辑",z.optString("album"),this::albumSearch);
        if(a.remote.api>=5)line(body,"信号路径","查看最近的设备记录",this::openSignal);
        line(body,screen.large()?"退出床头大按键":"床头大按键","放大切歌区域，收起随机和循环",()->{screen.large(!screen.large());close();});
        line(body,"断开遥控","电脑继续播放",()->{close();a.remote.disconnect("已断开遥控");}).setTextColor(0xffffab9f);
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
        if(!next.equals(zone)){close();zone=next;art="";}
        screen.update(z);
        if(z==null)return;
        String key=z.optString("art");
        if(!key.equals(art)||art.isEmpty()&&cover.getTag()!=null){
            art=key;screen.artwork(null);cover.setTag(null);
            if(!key.isEmpty())loadArt(cover,key);
        }
        if(pendingSearch!=null&&"ready".equals(a.remote.libraryStatus)&&!busy&&dialog!=null){
            String query=pendingSearch;pendingSearch=null;startSearch(query);
        }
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
                    if(target==cover?!art.equals(key):page!=generation)return;
                    if(target==cover){screen.artwork(bitmap);cover.setTag(key);}
                    else{target.setImageBitmap(bitmap);target.setVisibility(View.VISIBLE);}
                });
            }catch(Exception ignored){}
        });
    }
    void hide(){close();art="";screen.update(null);}
    void destroy(){io.shutdownNow();images.shutdownNow();thumbs.shutdownNow();}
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
        generation++;pendingSearch=null;busy=false;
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
        android.graphics.drawable.GradientDrawable bg=a.surface(0xff1b1e27);
        float r=a.dp(26);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});sheet.setBackground(bg);
        sheet.setPadding(a.dp(22),a.dp(10),a.dp(22),a.dp(18));
        View handle=new View(a);handle.setBackground(a.surface(0x50ffffff));
        LinearLayout.LayoutParams grip=new LinearLayout.LayoutParams(a.dp(38),a.dp(4));grip.gravity=Gravity.CENTER_HORIZONTAL;
        sheet.addView(handle,grip);
        LinearLayout head=row(sheet);head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(0,a.dp(8),0,a.dp(8));
        TextView heading=a.label(head,title,24,WHITE);heading.setMaxLines(2);heading.setEllipsize(TextUtils.TruncateAt.END);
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
        win.setGravity(Gravity.BOTTOM);win.setDimAmount(.64f);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        win.setLayout(Math.min(a.dp(520),a.getResources().getDisplayMetrics().widthPixels),WindowManager.LayoutParams.WRAP_CONTENT);
        opened.setCanceledOnTouchOutside(true);
        opened.setOnDismissListener(d->{if(dialog==opened){dialog=null;generation++;pendingSearch=null;busy=false;}});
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
        button.setTextColor(MINT);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        input.setOnEditorActionListener((v,id,event)->{click.run();return true;});
        return button;
    }
    private void highlight(Button b,boolean on){
        b.setSelected(on);b.setTextColor(on?0xff13241d:WHITE);
        b.setBackground(a.press(on?MINT:0x13ffffff,24));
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
            if(zone.equals(id))b.setTextColor(MINT);
        }
    }
    void sleep(){
        panel("睡眠定时");
        JSONObject z=current();timerTrack=z.optString("track");
        String left=z.optInt("sleep")>0?time(z.optInt("sleep"))+" 后暂停":
            z.optInt("sleepTracks")>0?"还剩 "+z.optInt("sleepTracks")+" 首":"锁屏后继续计时";
        a.label(body,outputs(z)+"  ·  "+left,15,MINT);
        a.label(body,"按时长",18,WHITE).setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout presets=row(body);
        for(int minutes:new int[]{15,30,45,60,90}){
            Button preset=small(presets,String.valueOf(minutes),()->command("sleep",minutes,null));
            preset.setContentDescription(minutes+" 分钟后暂停");highlight(preset,false);
        }
        EditText time=inlineField("自定义 1–720 分钟",true);
        submit(time,"按分钟",()->setTimer(time,720,false));
        if(z.optBoolean("canCount")){
            TextView t=a.label(body,"按歌曲",18,WHITE);t.setTypeface(Typeface.DEFAULT_BOLD);t.setPadding(0,a.dp(24),0,0);
            Button end=small(body,"本首播完暂停",()->command("sleepTracks",1,timerTrack));
            end.setBackground(a.press(0xffa1e7c2,14));end.setTextColor(0xff12251b);
            EditText count=inlineField("1–99 首，含本首",true);
            submit(count,"按首数",()->setTimer(count,99,true));
            note("换曲后暂停，可能听到下一首开头。");
        }
        if(z.optInt("sleep")>0||z.optInt("sleepTracks")>0)
            small(body,"取消当前定时",()->command("sleep",0,null)).setTextColor(0xffffa598);
    }
    private void setTimer(EditText input,int max,boolean count){
        String raw=input.getText().toString();
        if(!raw.matches("[1-9][0-9]{0,2}")||Integer.parseInt(raw)>max){
            input.setError("请输入 1–"+max);return;
        }
        command(count?"sleepTracks":"sleep",Integer.parseInt(raw),count?timerTrack:null);
    }
    void openSignal(){
        String id=zone;
        run(b->b.signal(id),r->{
            panel("最近的信号路径");
            JSONObject p=r.optJSONObject("path");
            if(p==null){note("没有匹配这台设备的记录");return;}
            a.label(body,p.optString("format")+" · "+p.optString("rate")+" · "+p.optInt("bits")+" bit · "+p.optInt("channels")+" 声道",19,MINT);
            note(p.optString("at")+"  "+p.optString("quality")+"  设备记录可能来自上一首");
            JSONArray steps=p.optJSONArray("stages");
            for(int i=0;steps!=null&&i<steps.length();i++){
                JSONObject step=steps.optJSONObject(i);if(step==null)continue;
                a.label(body,step.optString("name")+"   "+step.optString("detail"),16,WHITE);
            }
        });
    }
    void openQueue(){
        String id=zone;
        run(b->b.queue(id),this::showQueue);
    }
    private void showQueue(JSONObject r){
            panel("播放队列");
            JSONObject z=current();
            JSONArray items=r.optJSONArray("items");
            if(items==null){note("没有队列数据");return;}
            note(outputs(z)+" · "+items.length()+" 首"+(items.length()==100?"（前 100 首）":"")+
                (!z.isNull("queueSeconds")?" · 剩余 "+time(z.optInt("queueSeconds")):""));
            if(!z.isNull("radio")){
                boolean radio=z.optBoolean("radio");
                Switch sw=new Switch(a);sw.setText("Roon Radio 续播");sw.setTextSize(16);sw.setTextColor(WHITE);
                sw.setChecked(radio);
                sw.setThumbTintList(android.content.res.ColorStateList.valueOf(radio?MINT:MUTED));
                sw.setTrackTintList(android.content.res.ColorStateList.valueOf(radio?0xff41745f:0xff464a54));
                sw.setOnClickListener(v->{sw.setChecked(radio);command("radio",!radio,null);});
                body.addView(sw,new LinearLayout.LayoutParams(-1,a.dp(48)));
            }
            EditText filter=field("在队列中搜索",false);
            LinearLayout rows=a.column(body);
            Runnable render=()->{
                rows.removeAllViews();
                String q=filter.getText().toString().trim().toLowerCase(Locale.ROOT);
                for(int i=0;i<items.length();i++){
                    JSONObject item=items.optJSONObject(i);if(item==null||item.isNull("id"))continue;
                    String title=item.optString("title"),artist=item.optString("artist");
                    if(!(title+" "+artist).toLowerCase(Locale.ROOT).contains(q))continue;
                    long key=item.optLong("id");
                    boolean now=i==0&&title.equals(z.optString("title"))&&artist.equals(z.optString("artist"));
                    LinearLayout itemRow=row(rows);itemRow.setGravity(Gravity.CENTER_VERTICAL);
                    if(now){
                        Icon mark=new Icon(a,"mark","正在播放",19,()->{});
                        mark.color(MINT);mark.setClickable(false);itemRow.addView(mark,new LinearLayout.LayoutParams(a.dp(32),a.dp(48)));
                    }else{
                        TextView num=a.label(itemRow,String.valueOf(i+1),14,MUTED);
                        num.setWidth(a.dp(32));
                    }
                    Button button=line(itemRow,title,artist,()->command("playFrom",key,null));
                    TextView duration=a.label(itemRow,time(item.optInt("length",-1)),14,now?MINT:MUTED);
                    duration.setMinWidth(a.dp(40));duration.setGravity(Gravity.END);
                    if(now){button.setTextColor(MINT);button.setEnabled(false);}
                    else itemRow.setOnClickListener(v->button.performClick());
                }
                if(rows.getChildCount()==0)a.label(rows,"没有匹配的曲目",16,MUTED);
            };
            filter.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(Editable s){render.run();}
            });
            render.run();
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
            small(options,"清空最近",()->new AlertDialog.Builder(a).setMessage("清空电脑上的全部最近播放？收藏会保留。")
                .setPositiveButton("清空",(d,n)->changeCollection(data("id",zone,"op","clear"),true))
                .setNegativeButton("取消",null).show());
            TextView info=note("");
            LinearLayout rows=a.column(body);
            Runnable render=()->{
                highlight((Button)tabs.getChildAt(0),!recent);highlight((Button)tabs.getChildAt(1),recent);
                options.setVisibility(recent?View.VISIBLE:View.GONE);
                info.setText(recent?"在电脑本地保存，已配对的设备可见。":"点歌曲搜索，长按可移除收藏。");
                renderCollection(rows,r.optJSONArray(recent?"recent":"favorites"),!recent);
            };
            small(tabs,"收藏",()->{recent=false;render.run();});
            small(tabs,"最近播放",()->{recent=true;render.run();});
            render.run();
    }
    private void renderCollection(LinearLayout rows,JSONArray list,boolean favorites){
        rows.removeAllViews();
        if(list==null||list.length()==0){a.label(rows,"这里还没有歌曲",16,MUTED);return;}
        for(int i=0;i<list.length();i++){
            JSONObject item=list.optJSONObject(i);if(item==null)continue;
            String title=item.optString("title");
            Button b=line(rows,title,item.optString("artist")+" · "+item.optString("album"),()->openLibrary(title));
            if(favorites)b.setOnLongClickListener(v->{
                new AlertDialog.Builder(a).setMessage("移除收藏「"+title+"」？")
                    .setPositiveButton("移除",(d,n)->changeCollection(data("id",zone,"op","remove","value",item.optString("id")),true))
                    .setNegativeButton("取消",null).show();
                return true;
            });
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
            if(page.has("added")){close();toast("next".equals(page.optString("added"))?"已安排下一首":"已加到队尾");return;}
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
            if(!page.optString("subtitle").isEmpty())a.label(body,page.optString("subtitle"),17,MINT);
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
