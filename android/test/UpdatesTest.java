package local.bedside.remote;

import java.io.IOException;
import org.json.*;

public final class UpdatesTest {
    private static JSONObject release(String version) throws JSONException {
        JSONObject asset=new JSONObject().put("state","uploaded").put("name","Bedside-Android-"+version+".apk");
        return new JSONObject().put("tag_name","v"+version).put("draft",false).put("prerelease",false)
            .put("assets",new JSONArray().put(asset));
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        JSONObject windows=release("1.0.0");
        windows.getJSONArray("assets").getJSONObject(0).put("name","Bedside-Windows-x64-1.0.0.exe");
        JSONObject pending=release("2.0.0");
        pending.getJSONArray("assets").getJSONObject(0).put("state","starter");
        JSONArray releases=new JSONArray().put(windows).put(pending).put(release("0.11.11").put("draft",true))
            .put(release("0.11.12").put("prerelease",true)).put(release("0.12.0-beta")).put(release("0.01.0"))
            .put(release("0.12.0").put("assets",release("0.12.1").getJSONArray("assets")))
            .put(release("2.1.0").put("draft","false")).put(new JSONObject());
        try{Updates.latest(releases);throw new AssertionError();}catch(IOException expected){}
        releases.put(release("0.11.9")).put(release("0.11.10")).put(release("0.10.99"));
        check(Updates.latest(releases).equals("0.11.10"));
        check(Updates.newer("0.11.6","0.11.0"));
        check(!Updates.newer("0.11.6","0.11.6"));
        check(!Updates.newer("0.11.6","0.11.7"));
        check(Updates.page("0.11.6").equals("https://github.com/AKArrok/bedside-remote/releases/tag/v0.11.6"));
        try{Updates.page("1.0.0/other");throw new AssertionError();}catch(IllegalArgumentException expected){}
        System.out.println("PASS Android releases, asset, order, comparison and URL");
        if(args.length==1&&args[0].equals("--live")){
            String latest=Updates.check();
            System.out.println("Live Android release "+latest+", upgrade from 0.11.0 = "+Updates.newer(latest,"0.11.0"));
        }
    }
}
