package local.bedside.remote;

import android.bluetooth.*;
import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

// One framed request at a time. A dropped link must never replay a control request.
final class RadioPipe implements Bridge.Pipe {
    private static final UUID SERVICE=UUID.fromString("7ff3833a-efa7-4e70-99dc-f04938edb012");
    private final BluetoothDevice device;
    private volatile BluetoothSocket socket;
    private volatile boolean closed;
    private final ScheduledExecutorService watchdog=Executors.newSingleThreadScheduledExecutor();
    RadioPipe(Context c,String host){
        BluetoothAdapter a=c.getSystemService(BluetoothManager.class).getAdapter();
        if(a==null||!a.isEnabled())throw new IllegalArgumentException();
        device=a.getRemoteDevice(host.substring(3));
        if(device.getBondState()!=BluetoothDevice.BOND_BONDED)throw new IllegalArgumentException();
    }
    private static void drop(BluetoothSocket s){if(s!=null)try{s.close();}catch(IOException ignored){}}
    public void close(){closed=true;drop(socket);watchdog.shutdownNow();}
    public synchronized byte[] transfer(String path,String body,Map<String,String> headers,int limit) throws IOException {
        if(closed)throw new IOException();
        if(socket==null)socket=device.createRfcommSocketToServiceRecord(SERVICE);
        final BluetoothSocket s=socket;
        if(closed){drop(s);throw new IOException();}
        ScheduledFuture<?> timeout=watchdog.schedule(()->drop(s),(path.equals("/library")||path.equals("/lyrics"))?24:14,TimeUnit.SECONDS);
        try{
            if(!s.isConnected())s.connect();
            JSONObject frame=new JSONObject();
            try{
                frame.put("path",path).put("headers",new JSONObject(headers));
                if(body!=null)frame.put("body",body);
            }catch(org.json.JSONException e){throw new IOException(e);}
            byte[] data=frame.toString().getBytes(StandardCharsets.UTF_8);
            if(data.length>4096)throw new IOException();
            DataOutputStream out=new DataOutputStream(s.getOutputStream());
            out.writeInt(data.length);out.write(data);out.flush();
            DataInputStream in=new DataInputStream(s.getInputStream());
            int status=in.readInt(),size=in.readInt();
            if(size<0||size>limit)throw new IOException();
            byte[] answer=new byte[size];in.readFully(answer);
            if(status!=200)throw new Bridge.Failure(status);
            return answer;
        }catch(IOException e){
            if(!(e instanceof Bridge.Failure)){drop(s);socket=null;}
            throw e;
        }finally{timeout.cancel(false);}
    }
}
