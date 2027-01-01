package local.bedside.remote;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.json.*;

final class Updates {
    private static final String API="https://api.github.com/repos/AKArrok/bedside-remote/releases?per_page=10";
    private static final String NUMBER="(0|[1-9][0-9]{0,5})";
    private static final Pattern STABLE=Pattern.compile("v"+NUMBER+"\\."+NUMBER+"\\."+NUMBER);

    static String page(String version){
        if(!STABLE.matcher("v"+version).matches())throw new IllegalArgumentException();
        return "https://github.com/AKArrok/bedside-remote/releases/tag/v"+version;
    }

    static boolean newer(String candidate,String installed){
        String[] a=candidate.split("\\."),b=installed.split("\\.");
        for(int i=0;i<3;i++){
            int diff=Integer.parseInt(a[i])-Integer.parseInt(b[i]);
            if(diff!=0)return diff>0;
        }
        return false;
    }

    static String latest(JSONArray releases) throws IOException {
        String best=null;
        for(int i=0;i<releases.length();i++){
            JSONObject release=releases.optJSONObject(i);
            if(release==null||!Boolean.FALSE.equals(release.opt("draft"))||
                !Boolean.FALSE.equals(release.opt("prerelease")))continue;
            String tag=release.optString("tag_name");
            JSONArray assets=release.optJSONArray("assets");
            if(!STABLE.matcher(tag).matches()||assets==null)continue;
            String version=tag.substring(1);
            String name="Bedside-Android-"+version+".apk";
            for(int j=0;j<assets.length();j++){
                JSONObject asset=assets.optJSONObject(j);
                if(asset!=null&&"uploaded".equals(asset.optString("state"))&&name.equals(asset.optString("name"))){
                    if(best==null||newer(version,best))best=version;
                    break;
                }
            }
        }
        if(best==null)throw new IOException("No stable Android release");
        return best;
    }

    static String check() throws IOException,JSONException {
        HttpURLConnection c=(HttpURLConnection)new URL(API).openConnection();
        try{
            c.setConnectTimeout(5000);c.setReadTimeout(7000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept","application/vnd.github+json");
            c.setRequestProperty("User-Agent","Bedside-Remote-Android");
            if(c.getResponseCode()!=200)throw new IOException("Release lookup failed");
            byte[] body=Bridge.readBody(c,1024*1024);
            return latest(new JSONArray(new String(body,StandardCharsets.UTF_8)));
        }finally{c.disconnect();}
    }
}
