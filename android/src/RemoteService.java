package local.bedside.remote;

import android.app.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.Intent;
import android.media.*;
import android.media.session.*;
import android.os.*;
import java.util.concurrent.*;
import org.json.*;

public final class RemoteService extends Service {
    static final String CONNECT="connect", DISCONNECT="disconnect";
    private static final String CHANNEL="remote";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final LocalBinder binder=new LocalBinder();
    private final ExecutorService images=Executors.newSingleThreadExecutor();
    private volatile int coverEpoch;
    private String coverKey="";
    private Bitmap artwork,thumbnail;
    Bitmap artwork(){return artwork;}
    private MediaSession session;
    private NotificationManager notifications;
    private volatile Bridge bridge;
    private boolean busy;
    private long received, lastCommand=-1000;
    private int failures;
    private String noticeKey="";
    volatile String selected="";
    String message="输入电脑地址与配对码";
    JSONArray zones=new JSONArray();
    int api;
    String libraryStatus="",version="";
    int maxMinutes=720,maxTracks=99;
    JSONArray durations;
    private String preferred="";
    Bridge connection(){return bridge;}
    boolean fresh(){return running()&&current()!=null&&SystemClock.elapsedRealtime()-received<6500;}
    void reload(){
        if(running()&&!busy){main.removeCallbacks(poll);request(null,null);}
    }
    Runnable listener;
    final class LocalBinder extends Binder {
        RemoteService service(){return RemoteService.this;}
    }
    @Override public IBinder onBind(Intent intent){return binder;}
    boolean running(){return bridge!=null;}

    @Override public void onCreate(){
        super.onCreate();
        notifications=getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"电脑遥控",NotificationManager.IMPORTANCE_LOW));
        session=new MediaSession(this,"Bedside");
        session.setPlaybackToRemote(new VolumeProvider(VolumeProvider.VOLUME_CONTROL_FIXED,1,1){});
        session.setCallback(new MediaSession.Callback(){
            public void onPlay(){send("play");}
            public void onPause(){send("pause");}
            public void onSkipToPrevious(){send("previous");}
            public void onSkipToNext(){send("next");}
        },main);
        session.setSessionActivity(launch());
    }
    private PendingIntent launch(){
        return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){disconnect("请重新连接");return START_NOT_STICKY;}
        String op=intent.getAction();
        if(CONNECT.equals(op)){
            if(!running()){
                String ip=intent.getStringExtra("ip"), pin=intent.getStringExtra("pin");
                message="正在配对…";
                startForeground(1,notice(null));
                try{
                    String token=intent.getStringExtra("token");
                    if(ip==null||pin==null&&token==null)throw new IllegalArgumentException();
                    bridge=new Bridge(ip);
                    bridge.token=token;
                    android.content.SharedPreferences prefs=getSharedPreferences("output",0);
                    preferred=bridge.base.equals(prefs.getString("computer",""))?prefs.getString("zone",""):"";
                    request(pin,null);
                }catch(IllegalArgumentException ex){disconnect("请核对地址和配对码");}
            }
        }else if(DISCONNECT.equals(op)||!running())disconnect("已断开，电脑播放不受影响");
        else if(selected.equals(intent.getStringExtra("zone")))send(op);
        return START_NOT_STICKY;
    }
    JSONObject current(){
        for(int i=0;i<zones.length();i++){
            JSONObject z=zones.optJSONObject(i);
            if(z!=null&&selected.equals(z.optString("id")))return z;
        }
        return null;
    }
    void choose(String id){
        if(!running())return;
        selected=id;
        if(current()!=null)getSharedPreferences("output",0).edit()
            .putString("computer",bridge.base).putString("zone",id).apply();
        message=current()==null?"请选择播放区":"已连接 · "+current().optString("name");
        publish();
    }
    boolean allowed(String op){
        JSONObject z=current();
        JSONArray list=z==null?null:z.optJSONArray("actions");
        if(list==null)return false;
        String[] values=new String[list.length()];
        for(int i=0;i<values.length;i++)values[i]=list.optString(i);
        return Bridge.allowed(op,values,SystemClock.elapsedRealtime()-received);
    }
    void send(String op){
        if(!running()||!allowed(op)||SystemClock.elapsedRealtime()-lastCommand<550)return;
        if(busy&&commanding)return;
        lastCommand=SystemClock.elapsedRealtime();
        main.removeCallbacks(poll);
        // One serial worker. Invalidate a concurrent state read, never queue a
        // command behind a slow request without checking its age again.
        request(null,op);
    }
    private boolean commanding;
    private volatile int sequence;
    private final Runnable poll=()->{if(running()&&!busy)request(null,null);};
    private void request(String pin,String op){
        final Bridge client=bridge;
        final int seq=++sequence;
        final String id=selected;
        final long start=SystemClock.elapsedRealtime();
        busy=true;commanding=op!=null;
        worker.execute(()->{
            try{
                if(pin!=null)client.token=new JSONObject(client.pair(pin)).getString("token");
                if(op!=null){
                    if(SystemClock.elapsedRealtime()-start>1500||!valid(seq,id,client))throw new Bridge.Failure(408);
                    client.command(new JSONObject().put("id",id).put("action",op).toString());
                }
                JSONObject state=new JSONObject(client.state());
                main.post(()->{
                    if(seq!=sequence||bridge!=client)return;
                    busy=false;commanding=false;failures=0;
                    received=SystemClock.elapsedRealtime();
                    api=state.optInt("api");
                    version=state.optString("version");
                    maxMinutes=Math.min(720,state.optInt("maxMinutes",720));
                    maxTracks=api>=5?Math.min(99,state.optInt("maxTracks",99)):0;
                    durations=state.optJSONArray("durations");
                    libraryStatus=state.optString("library");
                    zones="ready".equals(state.optString("status"))?state.optJSONArray("zones"):null;
                    if(zones==null)zones=new JSONArray();
                    if(selected.isEmpty()&&zones.length()>0&&!preferred.isEmpty()){
                        selected=preferred;preferred="";
                        if(current()==null)selected="";
                    }
                    if(selected.isEmpty()&&zones.length()==1&&zones.optJSONObject(0)!=null)
                        selected=zones.optJSONObject(0).optString("id");
                    String status=state.optString("status");
                    String waiting="authorizing".equals(status)?"请在 Roon 扩展中启用 Bedside Remote":
                        "offline".equals(status)?"请在电脑上打开 Roon":"ready".equals(status)?"没有可用播放区":"正在连接 Roon…";
                    message=zones.length()==0?waiting:current()==null?"请选择播放区":"已连接 · "+current().optString("name");
                    publish();
                    main.postDelayed(poll,listener==null?2500:1200);
                });
            }catch(Exception error){
                final int code=error instanceof Bridge.Failure?((Bridge.Failure)error).code:0;
                main.post(()->{
                    if(seq!=sequence||bridge!=client)return;
                    busy=false;commanding=false;
                    if(pin!=null||code==401||code==403){
                        disconnect(code==429?"尝试过多，请等一分钟":code==401?"配对码错误或已过期":"连接失败，请检查电脑地址和 Wi-Fi");
                        return;
                    }
                    if(++failures>=8){disconnect("与电脑失去连接，请重新配对");return;}
                    zones=new JSONArray();
                    message=op==null?"连接中断，正在重试":"指令未确认，不会重复发送";
                    publish();
                    main.postDelayed(poll,2500);
                });
            }
        });
    }
    private boolean valid(int seq,String id,Bridge client){
        return sequence==seq&&bridge==client&&id.equals(selected);
    }

    private PendingIntent action(String op){
        Intent i=new Intent(this,RemoteService.class).setAction(op).putExtra("zone",selected);
        return PendingIntent.getService(this,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notice(JSONObject z){
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.bedside)
            .setContentIntent(launch()).setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle(z==null?"Bedside":z.optString("title"))
            .setContentText(z==null?message:z.optString("artist")+"  ·  "+z.optString("name"));
        if(z!=null&&thumbnail!=null)b.setLargeIcon(thumbnail);
        Notification.MediaStyle style=new Notification.MediaStyle().setMediaSession(session.getSessionToken());
        int count=0;
        if(allowed("previous")){b.addAction(android.R.drawable.ic_media_previous,"上一首",action("previous"));count++;}
        if(allowed("pause")){b.addAction(android.R.drawable.ic_media_pause,"暂停",action("pause"));count++;}
        else if(allowed("play")){b.addAction(android.R.drawable.ic_media_play,"播放",action("play"));count++;}
        if(allowed("next")){b.addAction(android.R.drawable.ic_media_next,"下一首",action("next"));count++;}
        int[] indices=new int[count];
        for(int i=0;i<count;i++)indices[i]=i;
        b.setStyle(style.setShowActionsInCompactView(indices));
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel,"断开",action(DISCONNECT));
        return b.build();
    }
    // One request shared by the player and the system media card, including while locked.
    private void loadCover(JSONObject zone){
        String key=zone==null?"":zone.optString("art");
        String identity=zone==null?"":selected+"|"+key;
        if(coverKey.equals(identity))return;
        coverKey=identity;artwork=null;thumbnail=null;
        final int epoch=++coverEpoch;
        final Bridge client=bridge;
        if(zone==null||client==null)return;
        images.execute(()->{
            if(epoch!=coverEpoch)return;
            Bitmap result=null;
            try{
                if(!key.isEmpty()){
                    byte[] data=client.cover(key);
                    BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(data,0,data.length,opt);
                    if(opt.outWidth>0&&opt.outHeight>0&&opt.outWidth<=1600&&opt.outHeight<=1600)
                        result=BitmapFactory.decodeByteArray(data,0,data.length);
                }
            }catch(Exception ignored){}
            final Bitmap actual=result;
            Bitmap source=actual==null?BlueHour.create():actual;
            float ratio=Math.min(1f,320f/Math.max(source.getWidth(),source.getHeight()));
            Bitmap small=Bitmap.createScaledBitmap(source,Math.max(1,Math.round(source.getWidth()*ratio)),
                Math.max(1,Math.round(source.getHeight()*ratio)),true);
            main.post(()->{
                if(epoch!=coverEpoch||bridge!=client)return;
                artwork=actual;thumbnail=small;noticeKey="";publish();
            });
        });
    }
    private void publish(){
        JSONObject z=current();
        loadCover(z);
        long actions=0;
        if(allowed("play"))actions|=PlaybackState.ACTION_PLAY;
        if(allowed("pause"))actions|=PlaybackState.ACTION_PAUSE;
        if(allowed("previous"))actions|=PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        if(allowed("next"))actions|=PlaybackState.ACTION_SKIP_TO_NEXT;
        boolean playing=z!=null&&"playing".equals(z.optString("state"));
        int state=z==null?PlaybackState.STATE_NONE:playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED;
        long position=z==null||z.isNull("position")?PlaybackState.PLAYBACK_POSITION_UNKNOWN:z.optLong("position")*1000;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions).setState(state,position,playing?1f:0f).build());
        session.setActive(z!=null);
        String key=coverKey+"|"+actions+"|"+message+"|"+(z==null?"":z.optString("title")+"|"+z.optString("artist")+"|"+z.optString("album")+"|"+z.optString("length"));
        if(!key.equals(noticeKey)){
            noticeKey=key;
            if(z==null)session.setMetadata(null);
            else {
                MediaMetadata.Builder metadata=new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE,z.optString("title"))
                .putString(MediaMetadata.METADATA_KEY_ARTIST,z.optString("artist"))
                .putString(MediaMetadata.METADATA_KEY_ALBUM,z.optString("album"))
                .putLong(MediaMetadata.METADATA_KEY_DURATION,z.optLong("length",-1)*1000);
                if(thumbnail!=null)metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,thumbnail);
                session.setMetadata(metadata.build());
            }
            if(running())notifications.notify(1,notice(z));
        }
        if(listener!=null)listener.run();
    }
    void disconnect(String reason){
        sequence++;bridge=null;selected="";busy=false;commanding=false;failures=0;
        api=0;libraryStatus="";version="";preferred="";
        main.removeCallbacks(poll);
        zones=new JSONArray();message=reason;
        publish();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    @Override public void onDestroy(){
        sequence++;bridge=null;
        main.removeCallbacksAndMessages(null);
        coverEpoch++;images.shutdownNow();worker.shutdownNow();
        session.release();
        super.onDestroy();
    }
}
