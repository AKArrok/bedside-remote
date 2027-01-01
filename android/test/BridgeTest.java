package local.bedside.remote;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

// JVM-only contract test. No Android device or network connection is used.
public final class BridgeTest {
    static Stub last;
    static int requests;
    static int status=200;
    static final class Stub extends HttpURLConnection {
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        Stub(URL url){super(url);requests++;}
        public void connect(){}
        public void disconnect(){}
        public boolean usingProxy(){return false;}
        public OutputStream getOutputStream(){return body;}
        public InputStream getInputStream(){
            return new ByteArrayInputStream("{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
        }
        public int getResponseCode(){return status;}
    }
    static void check(boolean result){ if(!result)throw new AssertionError(); }
    static void reject(String host){
        try{new Bridge(host);throw new AssertionError();}catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol -> new URLStreamHandler(){
            protected URLConnection openConnection(URL u){throw new AssertionError();}
            protected URLConnection openConnection(URL u,Proxy proxy){
                check(proxy==Proxy.NO_PROXY);
                return last=new Stub(u);
            }
        });
        for(String bad:new String[]{"localhost","8.8.8.8","127.0.0.1","10.1.1.1/redirect","10.0.0.1:80",
                "10.0.0.001","10.0.0.256","172.15.0.1","172.32.1.1","169.254.1.1","10.0.0.1@host"})reject(bad);
        final int[] frameCount={0};
        Bridge radio=new Bridge("bt:00:11:22:33:44:55",new Bridge.Pipe(){
            public byte[] transfer(String path,String body,java.util.Map<String,String> headers,int limit){
                switch(frameCount[0]++){
                    case 0:check(path.equals("/pair")&&headers.containsKey("X-Bedside-Key")&&headers.containsKey("X-Pair-Code"));break;
                    case 1:check(path.equals("/challenge")&&headers.containsKey("X-Bedside-Id")&&!headers.containsKey("Authorization"));break;
                    case 2:check(path.equals("/resume")&&headers.containsKey("X-Bedside-Signature"));break;
                    case 3:check(path.equals("/state")&&body==null&&headers.containsKey("Authorization"));break;
                    default:throw new AssertionError();
                }
                return new byte[0];
            }
            public void close(){check(frameCount[0]==4);}
        });
        radio.pair("123456","public");radio.auth("id",null);radio.auth("id","proof");
        radio.token="0123456789abcdef";radio.state();radio.close();
        new Bridge("172.16.0.1");new Bridge("172.31.254.1");
        String fragment="aB_-0123456789012345678901234567";
        String link="http://10.1.2.3:17895/#"+fragment;
        check(Bridge.fromLink(link.replace("17895","52123")).base.equals("http://10.1.2.3:52123"));
        for(String port:new String[]{"","0","1023","65536","01234","1234:5678","-1234"})reject("10.0.0.1:"+port);
        Bridge linked=Bridge.fromLink(" "+link+" ");
        check(linked.base.equals("http://10.1.2.3:17895")&&fragment.equals(linked.token));
        for(String bad:new String[]{link+"1",link.substring(0,link.length()-1),link.replace("10.1.2.3","8.8.8.8"),
            link.replace("17895","80"),link.replace("10.1","user@10.1"),link.replace("/#","/pair#"),link+"?other"}){
            try{Bridge.fromLink(bad);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        check(TimerInput.total("1","25",720)==85&&TimerInput.total("12","0",720)==720);
        check(TimerInput.total("","01",720)==1&&TimerInput.total("1","",720)==60);
        check(TimerInput.total("","",720)<0&&TimerInput.total("0","60",720)<0);
        check(TimerInput.total("12","01",720)<0&&TimerInput.total("01","00",30)<0);
        check(TimerInput.total("00","-1",720)<0&&TimerInput.total("1a","1",720)<0);
        Bridge b=new Bridge("10.1.2.3");
        try{b.pair("123");throw new AssertionError();}catch(IllegalArgumentException expected){}
        check(requests==0);
        b.pair("123456");
        check(last.getRequestMethod().equals("POST")&&!last.getInstanceFollowRedirects());
        check(last.getRequestProperty("Origin").equals(b.base));
        check(last.getRequestProperty("X-Pair-Code").equals("123456"));
        check(last.getURL().getPath().equals("/pair"));
        check(last.getRequestProperty("Authorization")==null);
        b.token="mock_session_data_42";
        b.state();
        check(last.getRequestMethod().equals("GET")&&last.getURL().getPath().equals("/state"));
        check(last.getRequestProperty("Authorization").equals("Bearer "+b.token));
        String payload="{\"id\":\"desk\",\"action\":\"pause\"}";
        b.command(payload);
        check(last.body.toString("UTF-8").equals(payload)&&last.getURL().getPath().equals("/command"));
        b.queue("区 A/B");
        check(last.getURL().getPath().equals("/queue/%E5%8C%BA%20A%2FB"));
        b.signal("out+1");
        check(last.getURL().getPath().equals("/signal/out%2B1"));
        b.cover("cover/?");
        check(last.getURL().getPath().equals("/art/cover%2F%3F"));
        check(last.getRequestProperty("Accept").contains("image/jpeg"));
        b.thumbnail("0123456789abcdef",39);
        check(last.getURL().getPath().equals("/thumb/0123456789abcdef/39"));
        b.thumbnail("0123456789abcdef",180);
        check(last.getURL().getPath().endsWith("/180"));
        try{b.thumbnail("0123456789abcdef",10000000);throw new AssertionError();}catch(IOException expected){}
        b.collection(null);
        check(last.getRequestMethod().equals("GET")&&last.getURL().getPath().equals("/collection"));
        b.collection("{\"op\":\"favorite\"}");
        check(last.getRequestMethod().equals("POST")&&last.getRequestProperty("Origin").equals(b.base));
        String search="{\"query\":\"微光\"}";
        b.library(search);
        check("android".equals(last.getRequestProperty("X-Bedside-Client")));
        check(last.getURL().getPath().equals("/library")&&last.body.toString("UTF-8").equals(search));
        check(last.getReadTimeout()>=18000);
        try{b.cover("..");throw new AssertionError();}catch(IOException expected){}
        for(int error:new int[]{302,401,403,409,429,503}){
            status=error;
            int before=requests;
            try{b.command(payload);throw new AssertionError();}catch(Bridge.Failure ex){check(ex.code==error);}
            check(requests==before+1);
        }
        String[] actions={"next","pause","unsafe"};
        check(Bridge.allowed("next",actions,500));
        check(!Bridge.allowed("pause",actions,6500));
        check(!Bridge.allowed("play",actions,50));
        check(!Bridge.allowed("unsafe",actions,50));
        System.out.println("PASS links, timer bounds, local endpoints, pairing, command, artwork, queue, signal, collection, library, redirects, stale controls");
    }
}
