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
    private static final int ACCENT=0xff80daee, INK=0xff062028, WHITE=0xfff3f5f7, MUTED=0xffa8bbc0;
    RemoteService remote;
    private Panels panels;
    private LinearLayout root,form,player,choices,entry;
    private ScrollView scroll;

    private TextView status;
    private Button connect,link,reconnect,bluetooth;
    private CheckBox remember;
    private String radioHost;
    private boolean checkedAuto;
    private String installed,available;
    private boolean checking,manualCheck;
    private TextView updateLink,detailUpdate;
    private EditText ip,pin;
    private String signature="";
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName name,IBinder service){
            remote=((RemoteService.LocalBinder)service).service();
            remote.listener=MainActivity.this::refresh;
            refresh();
            if(!checkedAuto){
                checkedAuto=true;
                if(!remote.running()&&remote.automatic())resumeSaved();
            }
        }
        public void onServiceDisconnected(ComponentName name){
            panels.hide();remote=null;connect.setEnabled(false);link.setEnabled(false);player.setVisibility(View.GONE);entry.setVisibility(View.VISIBLE);form.setVisibility(View.VISIBLE);choices.removeAllViews();signature="";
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
    Bitmap mural(){return BlueHour.create();}
    void atmosphere(int tint,boolean dim){
        if(dim){scroll.setBackgroundColor(0xff080808);return;}
        // Keep the brightest pool of colour behind the sleeve, away from the controls.
        Bitmap light=Bitmap.createBitmap(64,120,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(light);
        canvas.drawColor(0xff060c0e);
        Paint p=new Paint();
        p.setShader(new RadialGradient(49,28,69,new int[]{tint,tint&0xabffffff,tint&0x00ffffff},
            new float[]{0,.35f,1},Shader.TileMode.CLAMP));
        canvas.drawPaint(p);
        android.graphics.drawable.BitmapDrawable backdrop=new android.graphics.drawable.BitmapDrawable(getResources(),light);
        backdrop.setFilterBitmap(true);scroll.setBackground(backdrop);
    }
    android.graphics.drawable.Drawable press(int color,int radius){
        GradientDrawable base=surface(color),mask=surface(Color.WHITE);
        base.setCornerRadius(dp(radius));mask.setCornerRadius(dp(radius));
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x36ffffff),base,mask);
    }
    private EditText input(String hint,int type){
        EditText v=new EditText(this);
        v.setBackground(surface(0x15ffffff));v.setTextColor(WHITE);v.setHintTextColor(MUTED);
        v.setSingleLine();v.setInputType(type);v.setHint(hint);v.setPadding(dp(16),0,dp(16),0);
        v.setContentDescription(hint);v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(58));params.topMargin=dp(12);
        form.addView(v,params);return v;
    }
    Button button(LinearLayout parent,String text,boolean primary,View.OnClickListener click){
        Button b=new Button(this);
        b.setText(text);b.setAllCaps(false);b.setTextSize(17);b.setTextColor(primary?INK:WHITE);
        b.setStateListAnimator(null);b.setBackground(press(primary?ACCENT:0x13ffffff,14));b.setOnClickListener(click);
        b.setPadding(dp(3),0,dp(3),0);
        boolean row=parent.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams p=row?new LinearLayout.LayoutParams(0,dp(88),1):new LinearLayout.LayoutParams(-1,dp(57));
        p.setMargins(0,dp(12),row?dp(5):0,0);parent.addView(b,p);return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        setTheme(android.R.style.Theme_Material_NoActionBar);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(0xff060c0e);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        scroll=new ScrollView(this){
            @Override protected void onMeasure(int width,int height){
                if(panels!=null)panels.viewport(MeasureSpec.getSize(width)-getPaddingLeft()-getPaddingRight(),
                    MeasureSpec.getSize(height)-getPaddingTop()-getPaddingBottom());
                super.onMeasure(width,height);
            }
        };
        atmosphere(0xff174352,false);
        scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        root=column(null);root.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(root);
        setContentView(scroll);
        entry=column(root);
        int gap=dp(26);
        entry.setPadding(gap,dp(20),gap,dp(22));
        LinearLayout brand=column(entry);brand.setOrientation(LinearLayout.HORIZONTAL);brand.setGravity(Gravity.CENTER_VERTICAL);
        Icon mark=new Icon(this,"mark","",24,()->{});
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);mark.setClickable(false);mark.setFocusable(false);
        mark.color(ACCENT);brand.addView(mark,dp(26),dp(36));
        label(brand,"  Bedside",22,WHITE).setLetterSpacing(-.03f);
        try{installed=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(android.content.pm.PackageManager.NameNotFoundException e){throw new IllegalStateException(e);}
        updateLink=label(brand,"",14,ACCENT);
        updateLink.setLayoutParams(new LinearLayout.LayoutParams(0,dp(48),1));
        updateLink.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        updateLink.setOnClickListener(v->checkUpdate(true));
        ImageView hero=new Sleeve(this,17);
        hero.setImageBitmap(mural());hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.setBackground(surface(INK));hero.setClipToOutline(true);
        LinearLayout.LayoutParams banner=new LinearLayout.LayoutParams(-1,Math.min(dp(178),getResources().getDisplayMetrics().heightPixels/5));
        banner.setMargins(0,dp(22),0,dp(20));entry.addView(hero,banner);
        status=label(entry,"连接电脑",30,WHITE);
        form=column(entry);
        label(form,"输入电脑端的配对码。可用同一私人网络，或在下方选择蓝牙直连。",15,MUTED);
        ip=input("电脑 IPv4 地址",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        ip.setText(getPreferences(0).getString("host",""));
        ip.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        pin=input("六位配对码",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        pin.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        pin.setOnEditorActionListener((v,id,e)->{if(connect.isEnabled())connect();return true;});
        remember=new CheckBox(this);remember.setText("记住这台电脑，下次自动连接");
        remember.setTextColor(MUTED);remember.setTextSize(15);remember.setChecked(true);form.addView(remember,-1,dp(48));
        reconnect=button(form,"重新连接上次的电脑",true,v->resumeSaved());
        reconnect.setVisibility(View.GONE);
        connect=button(form,"连接并开启锁屏遥控",true,v->connect());
        connect.setEnabled(false);
        LinearLayout methods=rowMethods();
        bluetooth=button(methods,"蓝牙直连",false,v->chooseRadio());
        link=button(methods,"二维码链接",false,v->linkDialog());
        for(Button b:new Button[]{bluetooth,link})b.setLayoutParams(new LinearLayout.LayoutParams(0,dp(54),1));
        link.setEnabled(false);link.setBackground(press(Color.TRANSPARENT,14));link.setTextColor(ACCENT);
        label(form,"音频始终从电脑输出。",14,MUTED);
        choices=column(entry);
        player=column(root);
        player.setVisibility(View.GONE);
        player.setLayoutParams(new LinearLayout.LayoutParams(-1,-2,1));
        panels=new Panels(this,player);
        checkUpdate(false);
    }
    void detailUpdate(TextView link){
        detailUpdate=link;
        renderUpdate();
    }
    private void renderUpdate(){
        String text=available!=null?"更新 "+available+" ↗":checking&&manualCheck?"检查中…":"检查更新";
        updateLink.setText(text);
        updateLink.setContentDescription("Bedside "+installed+"，"+text);
        if(detailUpdate!=null)detailUpdate.setText(text+"   ·   当前版本 "+installed);
    }
    void checkUpdate(boolean manual){
        if(available!=null){openUpdate();return;}
        manualCheck|=manual;
        if(checking){renderUpdate();return;}
        checking=true;
        renderUpdate();
        new Thread(()->{
            String latest=null;
            try{latest=Updates.check();}
            catch(java.io.IOException|org.json.JSONException ignored){}
            String result=latest;
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                boolean show=manualCheck;
                checking=manualCheck=false;
                if(result!=null&&Updates.newer(result,installed))available=result;
                renderUpdate();
                if(!show)return;
                if(available!=null)openUpdate();
                else new android.app.AlertDialog.Builder(this).setTitle("Bedside "+installed)
                    .setMessage(result==null?"无法检查更新，请检查网络后重试。":"已是最新版")
                    .setPositiveButton("知道了",null).show();
            });
        },"Bedside updates").start();
    }
    private void openUpdate(){
        try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(Updates.page(available))));}
        catch(ActivityNotFoundException e){
            new android.app.AlertDialog.Builder(this).setMessage("请用浏览器打开 "+Updates.page(available))
                .setPositiveButton("知道了",null).show();
        }
    }
    private LinearLayout rowMethods(){
        LinearLayout row=column(form);
        row.setOrientation(LinearLayout.HORIZONTAL);row.setPadding(0,dp(10),0,0);return row;
    }
    private void resumeSaved(){
        if(remote==null||remote.running())return;
        String host=remote.savedHost();
        if(!host.isEmpty())start(host,null,null);
    }
    void confirmForget(){
        new android.app.AlertDialog.Builder(this).setMessage("忘记这台电脑并断开遥控？下次需要重新输入配对码。")
            .setPositiveButton("忘记",(d,n)->{if(remote!=null)remote.forget();}).setNegativeButton("取消",null).show();
    }
    private void chooseRadio(){
        if(radioHost!=null){
            radioHost=null;ip.setVisibility(View.VISIBLE);link.setVisibility(View.VISIBLE);
            pin.setText("");pin.setHint("六位配对码");
            bluetooth.setText("蓝牙直连");status.setText("连接电脑");return;
        }
        if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=0){
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},2);return;
        }
        android.bluetooth.BluetoothAdapter adapter=getSystemService(android.bluetooth.BluetoothManager.class).getAdapter();
        if(adapter==null||!adapter.isEnabled()){status.setText("请先开启蓝牙");return;}
        java.util.ArrayList<android.bluetooth.BluetoothDevice> paired=new java.util.ArrayList<>(adapter.getBondedDevices());
        String[] names=new String[paired.size()];
        for(int i=0;i<names.length;i++){
            android.bluetooth.BluetoothDevice d=paired.get(i);
            names[i]=d.getName()==null?d.getAddress():d.getName();
        }
        android.app.AlertDialog.Builder dialog=new android.app.AlertDialog.Builder(this).setTitle("选择已配对的电脑").setNegativeButton("取消",null);
        if(names.length==0)dialog.setMessage("请先在系统蓝牙设置中与电脑配对，再在电脑上启动 Bluetooth.cmd。");
        else dialog.setItems(names,(d,i)->{
            radioHost="bt:"+paired.get(i).getAddress();
            ip.setVisibility(View.GONE);link.setVisibility(View.GONE);bluetooth.setText("改用 Wi-Fi");
            pin.setText("");pin.setHint("蓝牙直连窗口的六位码");
            status.setText(names[i]);pin.requestFocus();
        });
        dialog.show();
    }
    @Override public void onRequestPermissionsResult(int id,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(id,permissions,grants);
        if(id==2&&grants.length>0&&grants[0]==0)chooseRadio();
    }
    private void linkDialog(){
        EditText url=new EditText(this);
        url.setSingleLine();url.setHint("粘贴完整配对链接");url.setContentDescription("完整配对链接");
        url.setSaveEnabled(false);url.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        android.app.AlertDialog d=new android.app.AlertDialog.Builder(this)
            .setTitle("使用二维码链接").setMessage("用手机相机识别电脑二维码，复制完整链接并粘贴。链接包含遥控权限，请勿分享。")
            .setView(url).setPositiveButton("连接",null).setNegativeButton("取消",null).create();
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d.show();
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String raw=url.getText().toString().trim();
            Bridge client;
            try{client=Bridge.fromLink(raw);}catch(IllegalArgumentException e){url.setError("请使用电脑显示的完整局域网链接");return;}
            if(remote==null||remote.running()){d.dismiss();return;}
            String host=android.net.Uri.parse(client.base).getHost();
            ip.setText(host);url.setText("");d.dismiss();start(host,null,client.token);
        });
    }
    private void connect(){
        String host=ip.getText().toString().trim(), code=pin.getText().toString();
        if(radioHost!=null)host=radioHost;
        else try{new Bridge(host);}catch(IllegalArgumentException e){ip.setError("请输入局域网 IPv4，不含端口");return;}
        if(!code.matches("[0-9]{6}")){pin.setError("请输入六位数字");return;}
        start(host,code,null);
    }
    private void start(String host,String code,String token){
        if(!host.startsWith("bt:"))getPreferences(0).edit().putString("host",host).apply();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(pin.getWindowToken(),0);
        connect.setEnabled(false);link.setEnabled(false);pin.setText("");status.setText("正在连接…");
        startForegroundService(new Intent(this,RemoteService.class).setAction(RemoteService.CONNECT)
            .putExtra("remember",remember.isChecked()).putExtra("resume",code==null&&token==null)
            .putExtra("ip",host).putExtra("pin",code).putExtra("token",token));
    }
    private void refresh(){
        boolean active=remote.running();
        JSONObject z=remote.current();
        boolean ready=active&&z!=null;
        if(ready!=(player.getVisibility()==View.VISIBLE))scroll.scrollTo(0,0);
        entry.setVisibility(ready?View.GONE:View.VISIBLE);
        form.setVisibility(active?View.GONE:View.VISIBLE);
        player.setVisibility(ready?View.VISIBLE:View.GONE);
        connect.setEnabled(!active);link.setEnabled(!active);
        bluetooth.setEnabled(!active);
        boolean saved=!remote.savedHost().isEmpty();
        reconnect.setVisibility(!active&&saved?View.VISIBLE:View.GONE);
        reconnect.setOnLongClickListener(v->{confirmForget();return true;});
        reconnect.setText(remote.savedHost().startsWith("bt:")?"通过蓝牙重新连接":"重新连接上次的电脑");
        connect.setBackground(press(saved?0x18ffffff:ACCENT,14));connect.setTextColor(saved?WHITE:INK);
        status.setText("输入电脑地址与配对码".equals(remote.message)?"连接电脑":remote.message);
        StringBuilder names=new StringBuilder(active?"on":"off");
        for(int i=0;i<remote.zones.length();i++){
            JSONObject item=remote.zones.optJSONObject(i);
            if(item!=null)names.append('|').append(item.optString("id")).append('|').append(item.optString("name"));
        }
        if(!signature.equals(names.toString())){
            signature=names.toString();choices.removeAllViews();
            if(active){
                for(int i=0;i<remote.zones.length();i++){
                    JSONObject item=remote.zones.optJSONObject(i);
                    if(item==null)continue;
                    String id=item.optString("id");
                    button(choices,item.optString("name"),false,v->remote.choose(id));
                }
                button(choices,"断开遥控",false,v->remote.disconnect("已断开遥控"));
            }
        }
        panels.update(z);
    }
    @Override protected void onStart(){
        super.onStart();
        bindService(new Intent(this,RemoteService.class),connection,BIND_AUTO_CREATE);
    }
    @Override protected void onStop(){
        manualCheck=false;
        panels.hide();
        if(remote!=null)remote.listener=null;
        remote=null;connect.setEnabled(false);link.setEnabled(false);
        unbindService(connection);super.onStop();
    }
    @Override protected void onDestroy(){panels.destroy();super.onDestroy();}
}
