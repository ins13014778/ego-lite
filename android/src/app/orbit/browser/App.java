package app.orbit.browser;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.WebView;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

public final class App extends Application {
    static App app;
    static int slot;
    static final String HOME="https://orbit.invalid/", DEMO=HOME+"demo";
    static final String[] NAMES={"","日常","工作","探索"};

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        app=this;
        String proc=getProcessName();
        slot=proc.endsWith(":s2")?2:proc.endsWith(":s3")?3:1;
        if(slot>1) WebView.setDataDirectorySuffix("orbit"+slot);
    }
    static SharedPreferences prefs(){return app.getSharedPreferences("space"+slot,0);}
    static JSONObject obj(Object... pairs){
        JSONObject o=new JSONObject();
        try{for(int i=0;i<pairs.length;i+=2)o.put((String)pairs[i],pairs[i+1]);}
        catch(JSONException e){throw new IllegalArgumentException(e);}
        return o;
    }
    static JSONObject err(String error){return obj("error",error);}
    static String asset(String name) {
        try(InputStream in=app.getAssets().open(name);ByteArrayOutputStream b=new ByteArrayOutputStream()){
            int n; byte[] buf=new byte[8192];while((n=in.read(buf))!=-1)b.write(buf,0,n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }catch(IOException ex){throw new IllegalStateException(ex);}
    }
    static String clip(String v,int n){return v==null?"":v.substring(0,Math.min(v.length(),n));}
    static String label(int s){return prefs().getString("name",NAMES[s]);}
}
