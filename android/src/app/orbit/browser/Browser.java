package app.orbit.browser;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;
import static app.orbit.browser.App.*;

/** Owned by one process per profile. All WebView calls execute on its main looper. */
final class Browser {
    static final Handler ui=new Handler(Looper.getMainLooper());
    static Browser instance;
    static Browser get(){
        if(instance==null){instance=new Browser();instance.restore();}
        return instance;
    }
    final LinkedHashMap<Integer,Tab> tabs=new LinkedHashMap<>();
    final ArrayDeque<String> events=new ArrayDeque<>();
    final String script=asset("driver.js");
    MainActivity screen;
    int next, revision;
    volatile Tab active;
    volatile boolean paused;
    final AtomicBoolean busy=new AtomicBoolean();
    final Random random=new Random();
    static final int MAX=8;
    static boolean safe(String url){
        if(url==null||url.length()>6000||url.indexOf('\\')>=0||url.matches(".*[\\p{Cntrl}\\s].*"))return false;
        try{
            java.net.URI u=new java.net.URI(url);
            return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&u.getRawUserInfo()==null;
        }catch(Exception e){return false;}
    }
    static String clean(String url){
        if(!safe(url))return "";
        return clip(Uri.parse(url).buildUpon().clearQuery().fragment(null).build().toString(),1024);
    }
    static boolean locked(){return app.getSystemService(KeyguardManager.class).isDeviceLocked() ||
        !app.getSystemService(PowerManager.class).isInteractive();}
    void event(String type){
        events.addFirst(new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date())+"   "+clip(type,90));
        if(events.size()>80)events.removeLast();
    }
    void restore(){
        next=prefs().getInt("next",1);
        paused=prefs().getBoolean("paused",false);
        int selected=prefs().getInt("selected",-1);
        try{
            JSONArray a=new JSONArray(prefs().getString("tabs","[]"));
            for(int i=0;i<a.length() && tabs.size()<MAX;i++){
                JSONObject entry=a.getJSONObject(i);
                String url=entry.optString("url");
                int id=entry.getInt("id");
                Tab t=new Tab(id,entry.optBoolean("agent"),safe(url)?url:HOME);
                tabs.put(id,t);next=Math.max(next,id+1);
                if(id==selected)active=t;
            }
        }catch(JSONException ignored){}
        if(tabs.isEmpty())open(HOME,false,true);
        else {if(active==null)active=tabs.values().iterator().next(); active.ensure();}
    }
    void save(){
        JSONArray a=new JSONArray();
        for(Tab t:tabs.values())a.put(obj("id",t.id,"url",clean(t.url),"agent",t.agent));
        prefs().edit().putString("tabs",a.toString()).putInt("next",next).putInt("selected",active==null?-1:active.id).putBoolean("paused",paused).apply();
    }
    void refresh(){if(screen!=null)screen.refresh();}
    void pause(boolean value){
        paused=value;revision++;save();event(value?"已交给用户":"已恢复自动化");refresh();
        if(screen!=null&&value)screen.cancelAgent();
    }
    void show(Tab t){
        if(t==null||!tabs.containsKey(t.id))return;
        active=t;t.ensure();if(screen!=null)screen.mount();save();refresh();
    }
    Tab open(String url,boolean agent,boolean focus){
        if(tabs.size()>=MAX)return null;
        Tab t=new Tab(next++,agent,url);tabs.put(t.id,t);
        if(focus||active==null)show(t);
        else {t.ensure();save();refresh();}
        return t;
    }
    void close(Tab t){
        tabs.remove(t.id);
        if(active==t){active=null;if(tabs.isEmpty())open(HOME,false,true);else show(tabs.values().iterator().next());}
        t.destroy();save();refresh();
    }
    void history(String key,Tab t){
        if(!safe(t.url)||t.url.startsWith(HOME))return;
        JSONArray a=new JSONArray().put(obj("title",clip(t.title,120),"url",clean(t.url)));
        try{
            JSONArray old=new JSONArray(prefs().getString(key,"[]"));
            for(int i=0;i<old.length()&&a.length()<100;i++){
                JSONObject it=old.getJSONObject(i);
                if(!it.optString("url").equals(clean(t.url)))a.put(it);
            }
        }catch(Exception ignored){}
        prefs().edit().putString(key,a.toString()).apply();
    }
    class Tab {
        final int id;
        final boolean agent;
        volatile String url,title="新标签页";
        WebView web;
        MutableContextWrapper wrapper;
        volatile int epoch=random.nextInt(8000000)+1;
        boolean loading=true,failed;
        Tab(int id,boolean agent,String url){this.id=id;this.agent=agent;this.url=url;}
        void ensure(){
            if(web!=null)return;
            wrapper=new MutableContextWrapper(screen==null?app:screen);
            web=new WebView(wrapper);
            sizeOffscreen();
            WebSettings s=web.getSettings();
            s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setSafeBrowsingEnabled(true);s.setSupportMultipleWindows(true);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setBuiltInZoomControls(true);s.setDisplayZoomControls(false);
            s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);
            s.setMediaPlaybackRequiresUserGesture(true);s.setGeolocationEnabled(false);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){
                    String u=r.getUrl().toString();
                    if(r.isForMainFrame()&&u.equals(HOME+"run")&&DEMO.equals(view.getUrl())){
                        if(screen!=null && Tab.this==active)screen.demo(Tab.this);
                        return true;
                    }
                    return !safe(u);
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                    Uri u=r.getUrl();
                    if(!"orbit.invalid".equalsIgnoreCase(u.getHost()))return null;
                    String file="/demo".equals(u.getPath())?"demo.html":"/".equals(u.getPath())?"home.html":null;
                    byte[] data=(file==null?"":asset(file)).getBytes(StandardCharsets.UTF_8);
                    HashMap<String,String> headers=new HashMap<>();
                    headers.put("Cache-Control","no-store");
                    headers.put("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
                    return new WebResourceResponse("text/html","UTF-8",file==null?404:200,file==null?"Not Found":"OK",headers,new ByteArrayInputStream(data));
                }
                @Override public void onPageStarted(WebView v,String u,Bitmap icon){
                    loading=true;failed=false;epoch++;url=u;refresh();
                }
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError error){
                    if(r.isForMainFrame()){loading=false;failed=true;event("加载失败 · "+error.getErrorCode());refresh();}
                }
                @Override public void onPageFinished(WebView v,String u){
                    if(web!=v || !Objects.equals(v.getUrl(),u))return;
                    url=u;loading=false;title=clip(v.getTitle(),180);
                    if(!failed)history("history",Tab.this);
                    CookieManager.getInstance().flush(); save();refresh();
                }
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                    if(web==v){destroy();failed=true;loading=false;event("网页已释放，可重载");refresh();}
                    return true;
                }
            });
            web.setWebChromeClient(new WebChromeClient(){
                @Override public void onProgressChanged(WebView w,int progress){if(active==Tab.this)refresh();}
                @Override public void onReceivedTitle(WebView v,String s){title=clip(s,180);refresh();}
                @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams params){
                    if(screen==null||!screen.foreground||active!=Tab.this)return false;
                    pause(true);return screen.chooseFile(cb);
                }
                @Override public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,Message m){
                    if(!gesture||tabs.size()>=MAX)return false;
                    Tab child=new Tab(next++,agent,HOME);
                    tabs.put(child.id,child);child.url=null;child.ensure();
                    ((WebView.WebViewTransport)m.obj).setWebView(child.web);m.sendToTarget();
                    show(child);return true;
                }
                @Override public void onCloseWindow(WebView w){if(tabs.containsKey(id))close(Tab.this);}
                @Override public boolean onJsAlert(WebView w,String u,String msg,JsResult result){
                    if(active!=Tab.this||screen==null||!screen.foreground){result.cancel();event("后台提示框已关闭");return true;}
                    return false;
                }
                @Override public boolean onJsConfirm(WebView w,String u,String msg,JsResult result){
                    if(active!=Tab.this||screen==null||!screen.foreground){result.cancel();return true;}
                    pause(true);return false;
                }
                @Override public boolean onJsPrompt(WebView w,String u,String msg,String value,JsPromptResult result){
                    if(active!=Tab.this||screen==null||!screen.foreground){result.cancel();return true;}
                    pause(true);return false;
                }
            });
            web.setDownloadListener((u,ua,cd,mime,len)->{
                if(screen!=null&&screen.foreground&&active==this&&safe(u))screen.download(u,ua,cd,mime);
            });
            if(url!=null)go(url);
        }
        void sizeOffscreen(){
            if(web==null||web.getParent()!=null)return;
            android.util.DisplayMetrics d=app.getResources().getDisplayMetrics();
            int width=d.widthPixels,height=Math.max(320,d.heightPixels-(int)(130*d.density));
            web.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            web.layout(0,0,width,height);
        }
        void go(String u){if(!safe(u))return;loading=true;failed=false;url=u;epoch++;web.loadUrl(u);}
        void destroy(){
            if(web==null)return;
            if(web.getParent()!=null)((ViewGroup)web.getParent()).removeView(web);
            WebView w=web;web=null;w.destroy();wrapper.setBaseContext(app);
        }
        JSONObject info(){
            return obj("tab",id,"title",title,"url",clean(url),"active",active==this,
                "owner",agent?"agent":"user","loading",loading,"failed",failed,"space",slot);
        }
        void evaluate(String op,JSONObject a,Consumer<JSONObject> done){
            if(web==null){done.accept(err("Page closed"));return;}
            try{a.put("op",op);a.put("epoch",epoch);}
            catch(Exception e){done.accept(err("Invalid input"));return;}
            String args=a.toString().replace("\u2028","\\u2028").replace("\u2029","\\u2029");
            web.evaluateJavascript("("+script+")("+args+")",raw->{
                JSONObject out;
                try{out=new JSONObject(raw);}
                catch(Exception e){out=err("Document changed. Get a new snapshot.");}
                done.accept(out);
            });
        }
        JSONObject shot(){
            int w=web.getWidth(),h=web.getHeight();
            if(w<1||h<1)return err("Page not laid out");
            float f=Math.min(1f,Math.min(900f/w,1800f/h));
            Bitmap b=Bitmap.createBitmap(Math.max(1,(int)(w*f)),Math.max(1,(int)(h*f)),Bitmap.Config.ARGB_8888);
            try{
                Canvas c=new Canvas(b);c.drawColor(Color.WHITE);c.scale(f,f);web.draw(c);
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                for(int q:new int[]{82,59,38,22}){out.reset();b.compress(Bitmap.CompressFormat.JPEG,q,out);if(out.size()<168000)break;}
                if(out.size()>=168000)return err("Screenshot too large");
                return obj("data",android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP),"mimeType","image/jpeg");
            }finally{b.recycle();}
        }
    }

    // Callers run on Binder/worker threads. Never block the UI waiting for WebView callbacks.
    JSONObject call(String op,JSONObject args){
        if(Looper.myLooper()==Looper.getMainLooper())return err("Worker thread required");
        if(!busy.compareAndSet(false,true))return err("SPACE_BUSY");
        CompletableFuture<JSONObject> result=new CompletableFuture<>();
        try{
            ui.post(()->{
                try{execute(op,args,result);}
                catch(Exception e){result.complete(err("Action unavailable: "+e.getClass().getSimpleName()));}
            });
            return result.get(37,TimeUnit.SECONDS);
        }catch(Exception e){result.complete(err("Cancelled"));return err("Action timed out or cancelled");}
        finally{busy.set(false);}
    }
    static final Set<String> ACTIONS=new HashSet<>(Arrays.asList("click","double_click","hover","focus","fill","type","select","press","tap","drag","screenshot"));
    void execute(String op,JSONObject a,CompletableFuture<JSONObject> result){
        if(result.isDone())return;
        if(locked()){result.complete(err("LOCKED: unlock the phone"));return;}
        if("status".equals(op)){result.complete(obj("space",slot,"name",label(slot),"paused",paused,"tabs",tabs.size(),"active",active.id));return;}
        if(paused){result.complete(err("USER_CONTROL: resume on the phone"));return;}
        if("handoff".equals(op)){pause(true);result.complete(obj("paused",true));return;}
        event("自动化 · "+op);
        if("tabs".equals(op)){
            JSONArray out=new JSONArray();for(Tab t:tabs.values())out.put(t.info());
            result.complete(obj("tabs",out));return;
        }
        if("events".equals(op)){result.complete(obj("events",new JSONArray(events)));return;}
        if("new_tab".equals(op)){
            String url=a.optString("url",HOME);
            if(!safe(url)){result.complete(err("HTTPS URL required"));return;}
            Tab t=open(url,true,a.optBoolean("focus",false));
            result.complete(t==null?err("8 tabs per space"):t.info());return;
        }
        if("finish".equals(op)){
            int n=0;for(Tab t:new ArrayList<>(tabs.values()))if(t.agent){close(t);n++;}
            result.complete(obj("closed",n));return;
        }
        Tab t=tabs.get(a.optInt("tab",active.id));
        if(t==null){result.complete(err("No such tab"));return;}
        if("close".equals(op)){
            if(!t.agent){result.complete(err("Only agent-created tabs can be closed remotely"));return;}
            close(t);result.complete(obj("closed",t.id));return;
        }
        t.ensure();
        switch(op){
            case "activate":show(t);result.complete(t.info());return;
            case "info":result.complete(t.info());return;
            case "navigate":
                String u=a.optString("url");
                if(!safe(u)){result.complete(err("HTTPS URL required"));return;}
                t.go(u);result.complete(t.info());return;
            case "back":case "forward":case "reload":
                if(op.equals("back")&&t.web.canGoBack())t.web.goBack();
                else if(op.equals("forward")&&t.web.canGoForward())t.web.goForward();
                else if(op.equals("reload"))t.web.reload();
                else {result.complete(err("No history entry"));return;}
                result.complete(obj("ok",true));return;
        }
        if("wait".equals(op)){
            long deadline=SystemClock.elapsedRealtime()+Math.min(20000,Math.max(300,a.optInt("timeout",10000)));
            poll(t,a,result,revision,deadline);return;
        }
        if(t.failed||t.loading||t.web==null){result.complete(err(t.failed?"Load failed":"PAGE_LOADING: call wait"));return;}
        int rev=revision,epoch=t.epoch;
        Runnable run=()->{
            if(result.isDone())return;
            if(paused||rev!=revision||epoch!=t.epoch||t.web==null||locked()){result.complete(err("Control or page changed"));return;}
            if("screenshot".equals(op)){result.complete(t.shot());return;}
            t.evaluate(op,a,data->{
                if(paused||rev!=revision||locked())result.complete(err("Control changed"));
                else result.complete(data);
            });
        };
        if(ACTIONS.contains(op)&&!DEMO.equals(t.web.getUrl())&&!HOME.equals(t.web.getUrl())){
            if(screen==null||!screen.foreground||active!=t){result.complete(err("NEEDS_FOREGROUND: show the tab on the phone to approve"));return;}
            screen.confirmAction(op,t,a,result,run);
        }else run.run();
    }
    void poll(Tab t,JSONObject args,CompletableFuture<JSONObject> result,int rev,long end){
        if(result.isDone())return;
        if(paused||rev!=revision||t.web==null||locked()){result.complete(err("Control or tab changed"));return;}
        if(t.failed){result.complete(err("Load failed"));return;}
        if(SystemClock.elapsedRealtime()>=end){result.complete(err("WAIT_TIMEOUT"));return;}
        Runnable repeat=()->ui.postDelayed(()->poll(t,args,result,rev,end),200);
        if(t.loading){repeat.run();return;}
        t.evaluate("wait",args,v->{
            if(v.has("error")||v.optBoolean("ok"))result.complete(v);else repeat.run();
        });
    }
}
