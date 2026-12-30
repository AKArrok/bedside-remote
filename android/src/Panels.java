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
    private final LinearLayout top;
    private final ImageView cover;
    private LinearLayout tools,body;
    private TextView clock,album;
    private SeekBar seek;
    private Button shuffle,loop,timer,star,collection,library,queue,signal,night;
    private AlertDialog dialog;
    private String zone="",art="",dragTrack,dragZone;
    private int generation;
    private boolean busy,dragging,dim;
    private String pendingSearch;
    private String timerTrack;

    Panels(MainActivity activity,LinearLayout player){
        a=activity;top=a.column(player);
        cover=new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cover.setContentDescription("专辑封面");
        int height=Math.min(a.dp(242),a.getResources().getDisplayMetrics().heightPixels/4);
        top.addView(cover,new LinearLayout.LayoutParams(-1,height));
        cover.setOnClickListener(v->albumSearch());
        album=a.label(top,"",16,MINT);album.setMaxLines(1);
        album.setOnClickListener(v->albumSearch());
        dim=a.getPreferences(0).getBoolean("night",false);
    }
    void progress(LinearLayout player){
        seek=new SeekBar(a);seek.setContentDescription("播放进度");
        player.addView(seek,new LinearLayout.LayoutParams(-1,a.dp(42)));
        clock=a.label(player,"",14,MUTED);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){
                JSONObject z=current();
                dragging=true;dragTrack=z.optString("track");dragZone=zone;
            }
            public void onProgressChanged(SeekBar bar,int value,boolean user){
                if(user)clock.setText(time(value)+" / "+time(current().optInt("length")));
            }
            public void onStopTrackingTouch(SeekBar bar){
                dragging=false;
                if(!zone.equals(dragZone)||!current().optString("track").equals(dragTrack)){
                    toast("播放区或歌曲已变，取消跳转");return;
                }
                command("seek",bar.getProgress(),dragTrack);
            }
        });
    }
    void controls(LinearLayout player){
        tools=a.column(player);
        LinearLayout modes=row(tools);
        shuffle=small(modes,"随机",()->command("shuffle",!current().optBoolean("shuffle"),null));
        loop=small(modes,"循环",()->{
            String mode=current().optString("loop");
            command("loop","disabled".equals(mode)?"loop":"loop".equals(mode)?"loop_one":"disabled",null);
        });
        timer=small(modes,"定时",this::sleep);
        LinearLayout first=row(tools);
        queue=small(first,"队列",this::openQueue);
        library=small(first,"曲库",()->openLibrary(""));
        star=small(first,"收藏",()->favorite());
        LinearLayout second=row(tools);
        small(second,"设备",this::devices);
        signal=small(second,"信号路径",this::openSignal);
        collection=small(second,"我的音乐",this::openCollection);
        night=small(row(tools),"夜间模式",()->{
            dim=!dim;a.getPreferences(0).edit().putBoolean("night",dim).apply();nightMode();
        });
        nightMode();
    }
    private void nightMode(){
        WindowManager.LayoutParams p=a.getWindow().getAttributes();
        p.screenBrightness=dim?0.08f:WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        a.getWindow().setAttributes(p);
        night.setText(dim?"退出夜间模式":"夜间模式");cover.setAlpha(dim?.55f:1f);
    }
    private JSONObject current(){
        JSONObject z=a.remote==null?null:a.remote.current();
        return z==null?new JSONObject():z;
    }
    private static String time(int seconds){
        if(seconds<0)return "–:––";
        return String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
    }
    private static String outputs(JSONObject z){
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
        if(!next.equals(zone)){close();zone=next;dragging=false;art="";}
        int visible=z==null?View.GONE:View.VISIBLE;
        top.setVisibility(visible);tools.setVisibility(visible);clock.setVisibility(visible);seek.setVisibility(visible);
        if(z==null)return;
        int api=a.remote.api;
        String key=z.optString("art");
        if(!key.equals(art)||key.isEmpty()){
            art=key;cover.setVisibility(View.GONE);cover.setImageDrawable(null);
            if(!key.isEmpty())loadArt(cover,key);
        }
        album.setText(z.optString("album"));album.setVisibility(album.length()>0?View.VISIBLE:View.GONE);
        int length=z.optInt("length",-1),pos=z.optInt("position",-1);
        if(!dragging){
            seek.setMax(Math.max(1,length-1));seek.setProgress(Math.max(0,pos));
            clock.setText(time(pos)+"   /   "+time(length)+"    ·    "+outputs(z));
        }
        seek.setEnabled(api>=3&&z.optBoolean("seekable"));
        shuffle.setEnabled(!z.isNull("shuffle"));shuffle.setText(z.optBoolean("shuffle")?"随机开":"随机关");
        String mode=z.optString("loop");
        loop.setEnabled(!z.isNull("loop"));loop.setText("loop_one".equals(mode)?"单曲循环":"loop".equals(mode)?"列表循环":"循环关");
        timer.setEnabled(api>=3);
        timer.setText(z.optInt("sleep")>0?time(z.optInt("sleep")):z.optInt("sleepTracks")>0?z.optInt("sleepTracks")+" 首":"睡眠定时");
        queue.setEnabled(api>=3);library.setEnabled(api>=4);signal.setEnabled(api>=5);
        star.setEnabled(!z.isNull("favorite")&&!z.optString("title").isEmpty());
        star.setText(z.optBoolean("favorite")?"已收藏":"收藏");
        collection.setEnabled(api>=6&&!z.isNull("favorite"));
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
                    target.setImageBitmap(bitmap);target.setVisibility(View.VISIBLE);
                });
            }catch(Exception ignored){}
        });
    }
    void hide(){close();art="";dragging=false;}
    void destroy(){io.shutdownNow();images.shutdownNow();}
    private void toast(String text){Toast.makeText(a,text,Toast.LENGTH_SHORT).show();}
    private void close(){
        generation++;pendingSearch=null;busy=false;
        if(dialog!=null)dialog.dismiss();
        dialog=null;
    }
    private void panel(String title){
        close();
        ScrollView scroll=new ScrollView(a);
        body=a.column(null);body.setPadding(a.dp(18),0,a.dp(18),a.dp(18));scroll.addView(body);
        dialog=new AlertDialog.Builder(a).setTitle(title).setView(scroll).setNegativeButton("关闭",null).create();
        AlertDialog opened=dialog;
        opened.setOnDismissListener(d->{if(dialog==opened){dialog=null;generation++;pendingSearch=null;busy=false;}});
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
        Button b=small(parent,title+(sub.isEmpty()?"":"\n"+sub),click);
        b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);b.setMaxLines(3);
        b.setPadding(a.dp(12),a.dp(10),a.dp(12),a.dp(10));b.setMinHeight(a.dp(54));
        b.getLayoutParams().height=ViewGroup.LayoutParams.WRAP_CONTENT;return b;
    }
    private TextView note(String value){return a.label(body,value,15,MUTED);}
    private EditText field(String hint,boolean number){
        EditText e=new EditText(a);e.setSingleLine();e.setHint(hint);e.setTextSize(16);
        e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if(number)e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        body.addView(e,new LinearLayout.LayoutParams(-1,a.dp(54)));return e;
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
    private void command(String action,Object value,String track){
        String payload=data("id",zone,"action",action,"value",value,"track",track).toString();
        run(b->b.command(payload),r->{close();a.remote.reload();toast("已提交");});
    }
    private void devices(){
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
    private void sleep(){
        panel("睡眠定时");
        JSONObject z=current();timerTrack=z.optString("track");
        note(outputs(z)+" · 电脑计时，锁屏后仍生效");
        if(z.optInt("sleep")>0||z.optInt("sleepTracks")>0)
            small(body,"取消当前定时",()->command("sleep",0,null));
        if(z.optBoolean("canCount")){
            small(body,"本首播完暂停",()->command("sleepTracks",1,timerTrack));
            EditText count=field("1–99 首，包含本首",true);
            small(body,"按首暂停",()->setTimer(count,99,true));
            note("在检测到换曲后暂停，可能听到下一首开头。手动跳曲或拖动进度会取消计数。");
        }
        LinearLayout presets=row(body);
        for(int minutes:new int[]{15,30,45,60,90})small(presets,String.valueOf(minutes),()->command("sleep",minutes,null));
        EditText time=field("自定义时长，1–720 分钟",true);
        small(body,"按分钟暂停",()->setTimer(time,720,false));
    }
    private void setTimer(EditText input,int max,boolean count){
        String raw=input.getText().toString();
        if(!raw.matches("[1-9][0-9]{0,2}")||Integer.parseInt(raw)>max){
            input.setError("请输入 1–"+max);return;
        }
        command(count?"sleepTracks":"sleep",Integer.parseInt(raw),count?timerTrack:null);
    }
    private void openSignal(){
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
    private void openQueue(){
        String id=zone;
        run(b->b.queue(id),r->{
            panel("播放队列");
            JSONObject z=current();
            JSONArray items=r.optJSONArray("items");
            if(items==null){note("没有队列数据");return;}
            note(outputs(z)+" · "+items.length()+" 首"+(items.length()==100?"（前 100 首）":"")+
                (!z.isNull("queueSeconds")?" · 剩余 "+time(z.optInt("queueSeconds")):""));
            if(!z.isNull("radio")){
                boolean radio=z.optBoolean("radio");
                small(body,radio?"关闭 Roon Radio 续播":"开启 Roon Radio 续播",()->command("radio",!radio,null));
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
                    Button button=line(rows,title,artist+"   "+time(item.optInt("length",-1)),()->command("playFrom",key,null));
                    if(i==0&&title.equals(z.optString("title"))&&artist.equals(z.optString("artist"))){
                        button.setTextColor(MINT);button.setEnabled(false);
                    }
                }
                if(rows.getChildCount()==0)a.label(rows,"没有匹配的曲目",16,MUTED);
            };
            filter.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(Editable s){render.run();}
            });
            render.run();
        });
    }
    private void favorite(){
        JSONObject z=current();
        changeCollection(data("id",zone,"op","favorite","value",!z.optBoolean("favorite"),"track",z.optString("track")),false);
    }
    private void changeCollection(JSONObject data,boolean reopen){
        run(b->b.collection(data.toString()),r->{
            a.remote.reload();
            if(reopen)openCollection();else toast(data.optBoolean("value")?"已收藏到电脑":"已取消收藏");
        });
    }
    private void openCollection(){
        run(b->b.collection(null),r->{
            panel("我的音乐");
            note("保存在电脑上，已配对设备可见。点歌曲可搜索，长按可移除收藏。");
            boolean record=r.optBoolean("record");
            LinearLayout options=row(body);
            small(options,record?"停止记录":"记录所有区",()->changeCollection(data("id",zone,"op","record","value",!record),true));
            small(options,"清空最近",()->new AlertDialog.Builder(a).setMessage("清空电脑上的全部最近播放？收藏会保留。")
                .setPositiveButton("清空",(d,n)->changeCollection(data("id",zone,"op","clear"),true))
                .setNegativeButton("取消",null).show());
            LinearLayout tabs=row(body),rows=a.column(body);
            small(tabs,"收藏",()->renderCollection(rows,r.optJSONArray("favorites"),true));
            small(tabs,"最近播放",()->renderCollection(rows,r.optJSONArray("recent"),false));
            renderCollection(rows,r.optJSONArray("favorites"),true);
        });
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

    private void albumSearch(){
        String name=current().optString("album");
        if(a.remote!=null&&a.remote.api>=4&&!name.isEmpty())openLibrary(name);
    }
    private void openLibrary(String query){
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
            if(page.has("added")){close();toast("next".equals(page.optString("added"))?"已安排下一首":"已加到队尾");return;}
            panel(page.optString("title","音乐资料库"));
            String rev=page.optString("revision");
            if(!page.optBoolean("actions")){
                EditText search=field("搜索歌曲、艺人、专辑",false);
                search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
                Runnable submit=()->{
                    String q=search.getText().toString().trim();if(!q.isEmpty())startSearch(q);
                };
                search.setOnEditorActionListener((v,id,e)->{submit.run();return true;});
                LinearLayout first=row(body),second=row(body);
                small(first,"搜索",submit);
                String[] labels={"专辑","艺人","歌单","流派","作曲家"},types={"albums","artists","playlists","genres","composers"};
                for(int i=0;i<labels.length;i++){
                    String category=types[i];
                    small(i<2?first:second,labels[i],()->browse(data("op","start","category",category)));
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
                    line(body,item.optString("title"),item.optString("subtitle"),
                        ()->browse(data("op","open","revision",rev,"index",index)));
                }else if("next".equals(action)||"end".equals(action)){
                    small(body,"next".equals(action)?"下一首播放":"加到队尾",
                        ()->browse(data("op","enqueue","revision",rev,"index",index,"position",action)));
                }
            }
            LinearLayout pages=row(body);
            if(page.optInt("offset")>0)small(pages,"上一页",()->browse(data("op","previous","revision",rev)));
            if(page.optBoolean("more"))small(pages,"下一页",()->browse(data("op","forward","revision",rev)));
        });
    }
}
