package local.bedside.remote;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final int MINT=0xffa1e7c2, INK=0xff10171d, WHITE=0xfff3f5f7, MUTED=0xffc0c9ce;
    RemoteService remote;
    private Panels panels;
    private LinearLayout root,form,player,choices;
    private TextView status,title,artist;
    private Button connect,prev,play,next,quit;
    private EditText ip,pin;
    private String signature="";
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName name,IBinder service){
            remote=((RemoteService.LocalBinder)service).service();
            remote.listener=MainActivity.this::refresh;
            refresh();
        }
        public void onServiceDisconnected(ComponentName name){
            remote=null;connect.setEnabled(false);player.setVisibility(View.GONE);
            status.setText("遥控服务已断开，请重新打开应用");
        }
    };

    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout column(LinearLayout parent){
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        if(parent!=null)parent.addView(v,new LinearLayout.LayoutParams(-1,-2));
        return v;
    }
    GradientDrawable surface(int color){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);bg.setCornerRadius(dp(17));return bg;
    }
    TextView label(LinearLayout parent,String text,int size,int color){
        TextView t=new TextView(this);
        t.setText(text);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(8),0,dp(6));
        if(size>21)t.setTypeface(Typeface.DEFAULT_BOLD);
        parent.addView(t);return t;
    }
    private EditText input(String hint,int type){
        EditText v=new EditText(this);
        v.setBackground(surface(0xff27333d));v.setTextColor(WHITE);v.setHintTextColor(MUTED);
        v.setSingleLine();v.setInputType(type);v.setHint(hint);v.setPadding(dp(16),0,dp(16),0);
        v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(58));params.topMargin=dp(12);
        form.addView(v,params);return v;
    }
    Button button(LinearLayout parent,String text,boolean primary,View.OnClickListener click){
        Button b=new Button(this);
        b.setText(text);b.setAllCaps(false);b.setTextSize(17);b.setTextColor(primary?INK:WHITE);
        b.setBackground(surface(primary?MINT:0xff303e47));b.setOnClickListener(click);
        b.setPadding(dp(3),0,dp(3),0);
        boolean row=parent.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams p=row?new LinearLayout.LayoutParams(0,dp(88),1):new LinearLayout.LayoutParams(-1,dp(57));
        p.setMargins(0,dp(12),row?dp(5):0,0);parent.addView(b,p);return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff293946,INK,0xff0c0e12});
        scroll.setBackground(bg);scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        root=column(null);root.setPadding(dp(24),dp(28),dp(24),dp(28));scroll.addView(root);
        setContentView(scroll);
        label(root,"Bedside",34,WHITE);
        status=label(root,"正在准备锁屏遥控…",16,MINT);
        form=column(root);
        label(form,"连接电脑",25,WHITE);
        label(form,"输入 Bedside 窗口中的电脑 IPv4 地址和六位配对码。请仅在可信的私人网络上使用。",16,MUTED);
        ip=input("电脑局域网 IPv4 地址",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        ip.setText(getPreferences(0).getString("host",""));
        pin=input("六位配对码",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        connect=button(form,"连接并开启锁屏遥控",true,v->connect());
        connect.setEnabled(false);
        player=column(root);player.setVisibility(View.GONE);
        choices=column(player);
        panels=new Panels(this,player);
        title=label(player,"",31,WHITE);artist=label(player,"",19,MUTED);
        title.setMaxLines(2);artist.setMaxLines(1);
        panels.progress(player);
        LinearLayout row=column(player);row.setOrientation(LinearLayout.HORIZONTAL);
        prev=button(row,"上一首",false,v->remote.send("previous"));
        play=button(row,"播放",true,v->remote.send(remote.allowed("pause")?"pause":"play"));
        next=button(row,"下一首",false,v->remote.send("next"));
        panels.controls(player);
        label(player,"锁屏后可使用系统媒体控件。切换播放区前请确认耳机和音量。",15,MUTED);
        quit=button(player,"断开遥控",false,v->remote.disconnect("已断开，电脑播放不受影响"));
        label(root,"音乐始终由电脑播放，手机不接收音频。",14,MUTED);
    }
    private void connect(){
        String host=ip.getText().toString().trim(), code=pin.getText().toString();
        try{new Bridge(host);}catch(IllegalArgumentException e){ip.setError("请输入局域网 IPv4，不含端口");return;}
        if(!code.matches("[0-9]{6}")){pin.setError("请输入六位数字");return;}
        getPreferences(0).edit().putString("host",host).apply();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
        connect.setEnabled(false);pin.setText("");status.setText("正在连接…");
        startForegroundService(new Intent(this,RemoteService.class).setAction(RemoteService.CONNECT)
            .putExtra("ip",host).putExtra("pin",code));
    }
    private void enable(Button b,boolean enabled){b.setEnabled(enabled);b.setAlpha(enabled?1f:.38f);}
    private void refresh(){
        boolean active=remote.running();
        form.setVisibility(active?View.GONE:View.VISIBLE);player.setVisibility(active?View.VISIBLE:View.GONE);
        connect.setEnabled(!active);status.setText(remote.message);
        StringBuilder names=new StringBuilder(remote.selected);
        for(int i=0;i<remote.zones.length();i++){
            JSONObject z=remote.zones.optJSONObject(i);
            if(z!=null)names.append('|').append(z.optString("id")).append('|').append(z.optString("name"));
        }
        if(!signature.equals(names.toString())){
            signature=names.toString();choices.removeAllViews();
            if(remote.current()==null){
                for(int i=0;i<remote.zones.length();i++){
                    JSONObject z=remote.zones.optJSONObject(i);
                    if(z==null)continue;
                    String id=z.optString("id");
                    button(choices,z.optString("name"),remote.selected.equals(id),v->remote.choose(id));
                }
            }
        }
        JSONObject z=remote.current();
        panels.update(z);
        title.setText(z==null?"":z.optString("title"));artist.setText(z==null?"":z.optString("artist"));
        play.setText(remote.allowed("pause")?"暂停":"播放");
        enable(prev,remote.allowed("previous"));enable(next,remote.allowed("next"));
        enable(play,remote.allowed("pause")||remote.allowed("play"));
    }
    @Override protected void onStart(){
        super.onStart();
        bindService(new Intent(this,RemoteService.class),connection,BIND_AUTO_CREATE);
    }
    @Override protected void onStop(){
        panels.hide();
        if(remote!=null)remote.listener=null;
        remote=null;connect.setEnabled(false);
        unbindService(connection);super.onStop();
    }
    @Override protected void onDestroy(){panels.destroy();super.onDestroy();}
}
