package local.bedside.remote;

import android.graphics.Typeface;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;
import org.json.*;

final class LyricsView {
    private static final int ACCENT=0xff80daee,MUTED=0xffa8bbc0,WHITE=0xfff4fafb;
    private final MainActivity a;
    private final Panels panel;
    private final TextView title,status;
    private final Button follow;
    private final ListView list;
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private JSONArray rows=new JSONArray();
    private final Lines adapter=new Lines();
    private String identity="";
    private int selected=-1,version;
    private boolean synced,manual,playing,closed;
    private long position=-1,observed;
    LyricsView(MainActivity a,LinearLayout body,Panels panel){
        this.a=a;this.panel=panel;
        title=a.label(body,"",18,WHITE);title.setSingleLine();title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        status=a.label(body,"",13,ACCENT);
        list=new ListView(a);list.setDivider(null);list.setDividerHeight(0);
        list.setPadding(0,a.dp(20),0,a.dp(120));list.setClipToPadding(false);
        list.setAdapter(adapter);
        FrameLayout frame=new FrameLayout(a);
        frame.addView(list,new FrameLayout.LayoutParams(-1,-1));
        body.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        follow=a.button(body,"回到当前行",false,v->{
            manual=false;list.smoothScrollBy(0,0);list.post(()->followCurrent(true));
        });
        body.removeView(follow);
        follow.setBackground(a.press(0xff19383f,26));
        FrameLayout.LayoutParams fp=new FrameLayout.LayoutParams(a.dp(146),a.dp(48),Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);
        fp.bottomMargin=a.dp(6);frame.addView(follow,fp);
        follow.setTextColor(ACCENT);follow.setVisibility(View.GONE);
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int state){
                if(synced&&state==SCROLL_STATE_TOUCH_SCROLL){manual=true;follow.setVisibility(View.VISIBLE);}
            }
            public void onScroll(AbsListView v,int first,int shown,int total){}
        });
    }
    private final class Lines extends BaseAdapter {
        public int getCount(){return rows.length();}
        public JSONObject getItem(int i){return rows.optJSONObject(i);}
        public long getItemId(int i){return i;}
        public boolean isEnabled(int i){return false;}
        public boolean areAllItemsEnabled(){return false;}
        public View getView(int i,View recycled,ViewGroup parent){
            TextView t=recycled instanceof TextView?(TextView)recycled:new TextView(a);
            t.setPadding(0,a.dp(12),a.dp(6),a.dp(12));
            t.setTextSize(synced?23:19);t.setTypeface(synced?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
            t.setTextColor(!synced?WHITE:i==selected?ACCENT:MUTED);
            t.setText(getItem(i).optString("text"));return t;
        }
    }
    void refresh(){
        if(closed||a.remote==null)return;
        JSONObject z=panel.current();
        String track=z.optString("track");
        long value=z.isNull("position")?-1:Math.round(z.optDouble("position",-1)*1000);
        boolean now="playing".equals(z.optString("state"));
        if(position!=value||playing!=now||!track.equals(identity)){
            position=value;observed=SystemClock.elapsedRealtime();playing=now;
        }
        if(track.equals(identity)&&version>0){followCurrent(false);return;}
        int seq=++version;identity=track;
        manual=false;selected=-1;synced=false;rows=new JSONArray();adapter.notifyDataSetChanged();
        list.setSelection(0);follow.setVisibility(View.GONE);
        title.setText(z.optString("title")+"  ·  "+z.optString("artist"));
        status.setOnClickListener(null);
        if(track.isEmpty()){status.setText("暂无播放曲目");return;}
        status.setText("正在查找歌词…");
        final Bridge connection=a.remote.connection();
        String id=z.optString("id");
        work.execute(()->{
            try{
                String input=new JSONObject().put("id",id).put("track",track).put("online",true).toString();
                JSONObject result=new JSONObject(connection.lyrics(input));
                if(!track.equals(result.optString("track")))throw new JSONException("track");
                main.post(()->{
                    if(closed||seq!=version||a.remote==null||connection!=a.remote.connection())return;
                    rows=result.optJSONArray("lines");if(rows==null)rows=new JSONArray();
                    synced=result.optBoolean("synced");
                    if(rows.length()==0){
                        status.setText(result.optBoolean("instrumental")?"纯音乐":"未找到匹配歌词，点此重试");
                        status.setOnClickListener(v->{identity="";refresh();});return;
                    }
                    String source=result.optString("source");
                    status.setText(("roon".equals(source)?"Roon":"lrc".equals(source)?"本地 LRC":"tags".equals(source)?"内嵌歌词":"LRCLIB")
                        +(synced?"   ·   逐行同步":"   ·   纯文本"));
                    adapter.notifyDataSetChanged();list.post(()->followCurrent(true));
                    main.removeCallbacks(clock);main.postDelayed(clock,220);
                });
            }catch(Exception e){
                main.post(()->{if(!closed&&seq==version){
                    status.setText("暂时无法读取歌词，点此重试");
                    status.setOnClickListener(v->{identity="";refresh();});
                }});
            }
        });
    }
    private final Runnable clock=new Runnable(){
        public void run(){
            if(closed||!synced)return;
            if(playing&&a.remote!=null&&a.remote.fresh())followCurrent(false);
            main.postDelayed(this,220);
        }
    };
    private void followCurrent(boolean jump){
        if(closed||!synced||position<0)return;
        long ms=position+(playing?Math.min(1800,SystemClock.elapsedRealtime()-observed):0);
        int index=-1;
        for(int i=0;i<rows.length()&&rows.optJSONObject(i).optLong("at")<=ms;i++)index=i;
        if(index==selected&&!jump)return;
        selected=index;
        if(!manual){
            follow.setVisibility(View.GONE);
            int y=list.getHeight()/4;
            if(jump)list.setSelectionFromTop(Math.max(0,index),y);
            else if(index>=0)list.smoothScrollToPositionFromTop(index,y,320);
        }
        for(int i=0;i<list.getChildCount();i++){
            TextView line=(TextView)list.getChildAt(i);
            line.setTextColor(list.getFirstVisiblePosition()+i==index?ACCENT:MUTED);
        }
    }
    void stop(){closed=true;main.removeCallbacksAndMessages(null);work.shutdownNow();}
}
