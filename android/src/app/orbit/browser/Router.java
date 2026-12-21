package app.orbit.browser;

import android.content.*;
import android.os.*;
import android.net.Uri;
import android.database.Cursor;
import org.json.*;
import java.security.SecureRandom;
import java.util.concurrent.*;
import static app.orbit.browser.App.*;

/** Private, same-UID IPC keeps the three WebView storage directories distinct. */
public class Router extends ContentProvider {
    public static final class Second extends Router {}
    public static final class Third extends Router {}
    @Override public boolean onCreate(){return true;}
    static Uri uri(int s){return Uri.parse("content://app.orbit.browser.space"+s);}
    static Bundle control(String name,int port){
        Bundle args=new Bundle();args.putInt("port",port);
        return app.getContentResolver().call(uri(1),name,null,args);
    }
    private static synchronized Bundle settings(String op,int port){
        SharedPreferences p=app.getSharedPreferences("bridge",0);
        if("rotate".equals(op)||!p.contains("token")){
            byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);
            String token=android.util.Base64.encodeToString(bytes,android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP|android.util.Base64.NO_PADDING);
            p.edit().putString("token",token).apply();
        }
        if("port".equals(op)&&!McpService.live&&port>=1024&&port<=65535)p.edit().putInt("port",port).apply();
        Bundle b=new Bundle();b.putBoolean("live",McpService.live);
        b.putInt("port",p.getInt("port",17890));b.putString("token",p.getString("token",""));
        b.putString("notice",McpService.notice);b.putInt("requests",McpService.calls.get());
        return b;
    }
    static JSONObject route(String name,JSONObject args){
        int s=args.optInt("space",1);
        if(s<1||s>3)return err("Space must be 1, 2 or 3");
        try{
            Bundle b=new Bundle(); b.putString("input",args.toString());
            Bundle r=app.getContentResolver().call(uri(s),"action",name,b);
            if(r==null)return err("Space unavailable");
            return new JSONObject(r.getString("output","{}"));
        }catch(Exception e){return err("Workspace not available");}
    }
    @Override public Bundle call(String method,String arg,Bundle extras){
        if(Binder.getCallingUid()!=android.os.Process.myUid())throw new SecurityException();
        if(!"action".equals(method)){
            if(slot!=1)throw new IllegalArgumentException();
            return settings(method,extras==null?0:extras.getInt("port"));
        }
        Bundle b=new Bundle();
        try{
            JSONObject data=new JSONObject(extras.getString("input","{}"));
            FutureTask<Browser> prepare=new FutureTask<>(Browser::get);
            Browser.ui.post(prepare);
            JSONObject response=prepare.get(18,TimeUnit.SECONDS).call(arg,data);
            String out=response.toString();
            b.putString("output",out.length()>260000?err("Result too big").toString():out);
        }catch(Exception e){b.putString("output",err("Could not initialize WebView").toString());}
        return b;
    }
    @Override public Cursor query(Uri uri,String[] p,String s,String[] a,String order){return null;}
    @Override public String getType(Uri u){return null;}
    @Override public Uri insert(Uri u,ContentValues v){return null;}
    @Override public int delete(Uri u,String s,String[] a){return 0;}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
}
