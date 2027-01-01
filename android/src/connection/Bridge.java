package local.bedside.remote;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

// Only direct private IPv4 endpoints. Never follow a redirect with a pairing
// code or bearer token. Fixed-length streaming prevents transparent POST retry.
final class Bridge {
    final String base;
    volatile String token;
    interface Pipe {
        byte[] transfer(String path, String body, Map<String,String> headers, int limit) throws IOException;
        void close();
    }
    final Pipe pipe;
    Bridge(String address,Pipe pipe){
        if(!address.matches("bt:([A-F0-9]{2}:){5}[A-F0-9]{2}")||pipe==null)throw new IllegalArgumentException();
        base=address;this.pipe=pipe;
    }
    void close(){if(pipe!=null)pipe.close();}

    Bridge(String address) {
        pipe=null;
        String[] endpoint=address.trim().split(":",-1);
        if(endpoint.length>2)throw new IllegalArgumentException();
        String ip=endpoint[0];
        String port=endpoint.length==2?endpoint[1]:"17895";
        if(!port.matches("[1-9][0-9]{3,4}")||Integer.parseInt(port)<1024||Integer.parseInt(port)>65535)
            throw new IllegalArgumentException();
        String[] parts = ip.split("\\.", -1);
        if (parts.length != 4) throw new IllegalArgumentException();
        for (String part : parts) {
            if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part)>255)
                throw new IllegalArgumentException();
        }
        int second=Integer.parseInt(parts[1]);
        if (!(ip.startsWith("192.168.") || ip.startsWith("10.") ||
            (parts[0].equals("172") && second>=16 && second<=31))) throw new IllegalArgumentException();
        base="http://"+ip+":"+port;
    }

    // Accept only the exact offline pairing format produced by the computer.
    static Bridge fromLink(String link){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "http://([0-9.]{7,15}:[0-9]{4,5})/#([A-Za-z0-9_-]{32})").matcher(link.trim());
        if(!m.matches())throw new IllegalArgumentException();
        Bridge client=new Bridge(m.group(1));
        client.token=m.group(2);
        return client;
    }

    static final class Failure extends IOException {
        final int code;
        Failure(int status) { code=status; }
    }

    String pair(String pin) throws IOException { return pair(pin,null); }
    String pair(String pin,String key) throws IOException {
        if(!pin.matches("[0-9]{6}"))throw new IllegalArgumentException();
        if(key==null)return exchange("/pair",pin,"");
        return new String(fetch("/pair",pin,"",false,Collections.singletonMap("X-Bedside-Key",key)),StandardCharsets.UTF_8);
    }
    String auth(String id,String signature) throws IOException {
        Map<String,String> h=new HashMap<>();
        h.put("X-Bedside-Id",id);
        if(signature!=null)h.put("X-Bedside-Signature",signature);
        return new String(fetch(signature==null?"/challenge":"/resume",null,"",false,h),StandardCharsets.UTF_8);
    }

    String state() throws IOException { return exchange("/state",null,null); }

    String command(String json) throws IOException { return exchange("/command",null,json); }

    String library(String json) throws IOException { return exchange("/library",null,json); }
    String lyrics(String json) throws IOException {return exchange("/lyrics",null,json);}
    String collection(String json) throws IOException { return exchange("/collection",null,json); }
    String queue(String zone) throws IOException { return exchange("/queue/"+segment(zone),null,null); }
    String signal(String zone) throws IOException { return exchange("/signal/"+segment(zone),null,null); }
    byte[] cover(String key) throws IOException { return fetch("/art/"+segment(key),null,null,true); }
    byte[] thumbnail(String revision,int index) throws IOException {
        if(!revision.matches("[A-Za-z0-9_-]{16}")||index<0||index>9999999)throw new IOException();
        return fetch("/thumb/"+revision+"/"+index,null,null,true);
    }

    private static String segment(String text) throws IOException {
        if(text==null||text.isEmpty()||text.equals(".")||text.equals(".."))throw new IOException();
        return URLEncoder.encode(text,"UTF-8").replace("+","%20").replace("%7E","~")
            .replace("%21","!").replace("%27","'").replace("%28","(").replace("%29",")");
    }

    private String exchange(String path,String pin,String body) throws IOException {
        return new String(fetch(path,pin,body,false),StandardCharsets.UTF_8);
    }

    private byte[] fetch(String path,String pin,String body,boolean image) throws IOException {
        return fetch(path,pin,body,image,Collections.emptyMap());
    }
    private byte[] fetch(String path,String pin,String body,boolean image,Map<String,String> extra) throws IOException {
        Map<String,String> headers=new HashMap<>(extra);
        if(pin!=null)headers.put("X-Pair-Code",pin);
        else if(!headers.containsKey("X-Bedside-Id")){
            if(token==null||!token.matches("[A-Za-z0-9_-]{16,128}"))throw new Failure(401);
            headers.put("Authorization","Bearer "+token);
        }
        int limit=(image?4:1)*1024*1024;
        if(pipe!=null)return pipe.transfer(path,body,headers,limit);
        HttpURLConnection c=(HttpURLConnection)new URL(base+path).openConnection(Proxy.NO_PROXY);
        try {
            c.setUseCaches(false);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("X-Bedside-Client","android");
            c.setConnectTimeout(3500);
            c.setReadTimeout((path.equals("/library")||path.equals("/lyrics"))?19000:6500);
            c.setRequestProperty("Accept",image?"image/jpeg,image/png":"application/json");
            for(Map.Entry<String,String> h:headers.entrySet())c.setRequestProperty(h.getKey(),h.getValue());
            if (body!=null) {
                byte[] payload=body.getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");
                c.setRequestProperty("Origin",base);
                c.setRequestProperty("Content-Type","application/json");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(payload.length);
                try(OutputStream out=c.getOutputStream()){ out.write(payload); }
            }
            int status=c.getResponseCode();
            if (status!=200) throw new Failure(status);
            return readBody(c,limit);
        } finally { c.disconnect(); }
    }

    static byte[] readBody(HttpURLConnection c,int limit) throws IOException {
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[4096];
            for(int n;(n=in.read(buffer))!=-1;){
                if(out.size()+n>limit)throw new IOException("Oversized response");
                out.write(buffer,0,n);
            }
            return out.toByteArray();
        }
    }

    static boolean allowed(String op, String[] actions, long ageMs) {
        return ageMs>=0 && ageMs<6500 &&
            Arrays.asList("previous","play","pause","next").contains(op) &&
            Arrays.asList(actions).contains(op);
    }
}
