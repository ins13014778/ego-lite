package app.orbit.browser;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;
import android.window.OnBackInvokedDispatcher;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static app.orbit.browser.App.*;

public class MainActivity extends Activity {
    public static final class Second extends MainActivity {}
    public static final class Third extends MainActivity {}
    static final int INK=0xff16213f,GRAY=0xff63718e,BLUE=0xff3454e7,SOFT=0xffecf0fc,
        WHITE=0xffffffff,BG=0xfff6f8ff,GREEN=0xff09745e,RED=0xffbc3f48;
    Browser b;
    FrameLayout content;
    ProgressBar progress;
    EditText address;
    TextView space,tabs,control;
    volatile boolean foreground;
    Dialog panel;
    ValueCallback<Uri[]> fileCallback;
    ModelAgent agent;
    final Handler handler=new Handler(Looper.getMainLooper());
    int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    GradientDrawable round(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    LinearLayout row(boolean vertical){
        LinearLayout l=new LinearLayout(this);l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(vertical?Gravity.START:Gravity.CENTER_VERTICAL);return l;
    }
    TextView text(String str,int size,int color,boolean strong){
        TextView t=new TextView(this);t.setText(str);t.setTextSize(size);t.setTextColor(color);
        if(strong)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);return t;
    }
    void ripple(View v,int bg,int r){
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x263154ef),round(bg,r),round(WHITE,r)));
    }
    TextView button(String s,int color,int bg,Runnable act){
        TextView t=text(s,14,color,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(11),dp(5),dp(11),dp(5));
        ripple(t,bg,15);t.setOnClickListener(v->act.run());return t;
    }
    EditText input(String hint,String val){
        EditText e=new EditText(this);e.setHint(hint);e.setText(val);e.setTextColor(INK);e.setHintTextColor(GRAY);
        e.setBackground(round(BG,14));e.setPadding(dp(14),dp(11),dp(14),dp(11));e.setSingleLine(true);
        e.setTextSize(15);e.setMinHeight(dp(48));return e;
    }
    void full(LinearLayout l,View v,int size,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,size<0?size:dp(size));
        p.topMargin=dp(gap);l.addView(v,p);
    }
    void weight(LinearLayout l,View v,int h,int side){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),1);
        p.leftMargin=p.rightMargin=dp(side);l.addView(v,p);
    }
    void toast(String t){Toast.makeText(this,t,Toast.LENGTH_SHORT).show();}
    void copy(String label,String s,boolean sensitive){
        ClipData d=ClipData.newPlainText(label,s);
        if(sensitive){
            PersistableBundle pb=new PersistableBundle();pb.putBoolean("android.content.extra.IS_SENSITIVE",true);
            d.getDescription().setExtras(pb);
        }
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(d);toast("已复制"+label);
    }
    void blur(){
        address.clearFocus();content.requestFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(address.getWindowToken(),0);
    }
    @Override protected void onCreate(Bundle s){
        super.onCreate(s);
        b=Browser.get();b.screen=this;
        LinearLayout root=row(true);root.setBackgroundColor(WHITE);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((v,in)->{
            if(Build.VERSION.SDK_INT>=30){
                Insets p=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(p.left,p.top,p.right,p.bottom);
            }return in;
        });
        LinearLayout top=row(false);top.setPadding(dp(12),dp(6),dp(12),dp(6));
        space=button("",BLUE,SOFT,this::spaces);space.setTextSize(13);space.setSingleLine();
        top.addView(space,dp(63),dp(42));
        address=input("输入网址或搜索","");address.setTextSize(14);address.setMinHeight(dp(40));address.setBackground(round(BG,16));
        address.setPadding(dp(12),0,dp(10),0);address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO);address.setSelectAllOnFocus(true);
        address.setOnFocusChangeListener((v,f)->{if(f){String u=b.active.url;address.setText(HOME.equals(u)?"":u);address.selectAll();}else refresh();});
        address.setOnEditorActionListener((v,code,key)->{
            if(code==EditorInfo.IME_ACTION_GO||code==EditorInfo.IME_ACTION_DONE||key!=null&&key.getKeyCode()==KeyEvent.KEYCODE_ENTER){
                navigate(v.getText().toString());return true;
            }return false;
        });
        weight(top,address,42,7);
        tabs=button("1",INK,SOFT,this::tabs);tabs.setContentDescription("标签页");top.addView(tabs,dp(44),dp(42));
        full(root,top,56,0);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);full(root,progress,2,0);
        content=new FrameLayout(this);content.setBackgroundColor(BG);content.setFocusableInTouchMode(true);
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bar=row(false);bar.setPadding(dp(6),dp(5),dp(6),dp(5));
        nav(bar,"后退",0,()->goBack(false));nav(bar,"主页",1,()->navigate(HOME));nav(bar,"助手",2,()->ModelAgent.panel(this));
        nav(bar,"MCP",3,this::bridge);nav(bar,"更多",4,this::menu);
        control=button("",BLUE,SOFT,this::toggle);control.setTextSize(12);control.setPadding(dp(5),0,dp(5),0);
        weight(bar,control,40,2);full(root,bar,66,0);
        setContentView(root);
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->goBack(true));
        mount();
    }
    void nav(LinearLayout parent,String name,int icon,Runnable action){
        LinearLayout box=row(true);box.setGravity(Gravity.CENTER);ripple(box,WHITE,14);box.setOnClickListener(v->action.run());
        box.setContentDescription(name);
        View glyph=new View(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                c.scale(getWidth()/28f,getHeight()/28f);p.setColor(icon==2?BLUE:INK);p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(2.05f);
                Path q=new Path();
                if(icon==0){q.moveTo(17,6);q.lineTo(9,14);q.lineTo(17,22);}
                if(icon==1){q.moveTo(5,12);q.lineTo(14,5);q.lineTo(23,12);q.lineTo(23,22);q.lineTo(17,22);q.lineTo(17,16);q.lineTo(11,16);q.lineTo(11,22);q.lineTo(5,22);q.close();}
                if(icon==2){
                    p.setStyle(Paint.Style.FILL);q.moveTo(12,2);q.quadTo(13,12,23,14);q.quadTo(13,15,12,26);q.quadTo(11,15,1,14);q.quadTo(11,12,12,2);
                    c.drawCircle(22,6,2.5f,p);
                }
                if(icon==3){c.drawRoundRect(4,6,24,20,4,4,p);c.drawLine(10,24,18,24,p);c.drawLine(9,11,12,13,p);c.drawLine(12,13,9,15,p);c.drawLine(16,15,19,15,p);}
                if(icon==4){p.setStyle(Paint.Style.FILL);for(int x=6;x<=22;x+=8)c.drawCircle(x,14,1.95f,p);}
                c.drawPath(q,p);
            }
        };
        box.addView(glyph,dp(27),dp(27));TextView lbl=text(name,11,icon==2?BLUE:GRAY,true);lbl.setGravity(Gravity.CENTER);
        box.addView(lbl,-1,dp(19));weight(parent,box,56,0);
    }
    void mount(){
        Browser.Tab t=b.active;t.ensure();
        if(t.web.getParent()!=content){
            if(t.web.getParent()!=null)((ViewGroup)t.web.getParent()).removeView(t.web);
            content.removeAllViews();content.addView(t.web,new FrameLayout.LayoutParams(-1,-1));
        }
        for(Browser.Tab x:b.tabs.values())if(x.wrapper!=null)x.wrapper.setBaseContext(this);
        refresh();
    }
    void refresh(){
        if(address==null||b.active==null)return;
        Browser.Tab t=b.active;
        if(!address.hasFocus()){
            String u=t.url;
            String label=u==null?"新标签页":HOME.equals(u)?"搜索或输入网址":DEMO.equals(u)?"自动化体验":Uri.parse(u).getHost();
            if(!Objects.equals(address.getText().toString(),label)){address.setText(label);address.setSelection(0);}
            address.setTextColor(t.failed?RED:HOME.equals(u)?GRAY:INK);
        }
        space.setText(clip(label(slot),3));tabs.setText(String.valueOf(b.tabs.size()));
        progress.setVisibility(t.loading?View.VISIBLE:View.INVISIBLE);
        if(t.web!=null)progress.setProgress(t.web.getProgress());
        control.setText(b.paused?"恢复":"接管");control.setTextColor(b.paused?GREEN:BLUE);
    }
    void navigate(String target){
        String url=target.trim();blur();if(url.isEmpty())return;
        if(!url.contains("://")){
            if(url.contains(".")&&!url.contains(" "))url="https://"+url;
            else url="https://www.bing.com/search?q="+Uri.encode(url);
        }
        if(!Browser.safe(url)){toast("请使用有效的 HTTPS 网址");return;}
        b.active.ensure();b.active.go(url);refresh();
    }
    void toggle(){
        if(!b.paused){b.pause(true);toast("已暂停本空间的自动化");}
        else new AlertDialog.Builder(this).setTitle("恢复此空间的自动化？").setMessage("已连接的客户端将能读取页面文字、打开和切换标签。")
            .setPositiveButton("恢复",(d,w)->b.pause(false)).setNegativeButton("取消",null).show();
    }
    void goBack(boolean system){
        if(address.hasFocus()){blur();return;}
        if(b.active.web!=null&&b.active.web.canGoBack())b.active.web.goBack();
        else if(system){if(slot==1)moveTaskToBack(true);else finish();}
        else toast("已是第一页");
    }
    @Override public void onBackPressed(){goBack(true);}
    @Override protected void onResume(){super.onResume();foreground=true;if(b!=null){b.screen=this;mount();}}
    @Override protected void onPause(){foreground=false;if(b!=null){b.save();CookieManager.getInstance().flush();}super.onPause();}
    @Override protected void onDestroy(){
        cancelAgent();
        if(b!=null&&b.screen==this){
            b.screen=null;content.removeAllViews();
            for(Browser.Tab t:b.tabs.values())if(t.wrapper!=null)t.wrapper.setBaseContext(app);
        }
        if(panel!=null)panel.dismiss();handler.removeCallbacksAndMessages(null);
        if(fileCallback!=null)fileCallback.onReceiveValue(null);super.onDestroy();
    }
    void cancelAgent(){if(agent!=null){agent.stop();agent=null;}}
    LinearLayout sheet(String title,String hint){
        blur();if(panel!=null)panel.dismiss();
        panel=new Dialog(this,android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        panel.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll=new ScrollView(this);scroll.setBackground(round(WHITE,26));
        LinearLayout l=row(true);l.setPadding(dp(21),dp(21),dp(21),dp(25));scroll.addView(l);
        LinearLayout heading=row(false);weight(heading,text(title,21,INK,true),42,0);
        TextView x=button("×",GRAY,BG,this::dismiss);x.setTextSize(21);x.setContentDescription("关闭");
        heading.addView(x,dp(42),dp(42));full(l,heading,44,0);
        if(!hint.isEmpty()){TextView h=text(hint,13,GRAY,false);h.setLineSpacing(dp(3),1);full(l,h,-2,8);}
        panel.setContentView(scroll);Window w=panel.getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);w.setDimAmount(.30f);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        panel.show();w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels,dp(590)),-2);
        return l;
    }
    void dismiss(){if(panel!=null)panel.dismiss();}
    TextView option(LinearLayout l,String title,Runnable r){
        TextView x=button(title,INK,BG,r);x.setGravity(Gravity.CENTER_VERTICAL);x.setPadding(dp(16),dp(13),dp(16),dp(13));
        x.setMinHeight(dp(49));x.setMaxLines(3);x.setEllipsize(TextUtils.TruncateAt.END);
        full(l,x,-2,9);return x;
    }
    void primary(LinearLayout l,String title,Runnable r){full(l,button(title,WHITE,BLUE,r),50,15);}
    void spaces(){
        LinearLayout l=sheet("工作空间","每个空间独立保存登录、标签和历史。切换后，原页面仍可由已授权的客户端操作。");
        for(int i=1;i<=3;i++){
            int v=i;
            option(l,"0"+v+"     "+NAMES[v]+(i==slot?"     · 当前空间":"     ↗"),()->{
                dismiss();if(v!=slot)startActivity(new Intent(this,v==1?MainActivity.class:v==2?Second.class:Third.class)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            }).setTextColor(v==slot?BLUE:INK);
        }
    }
    void tabs(){
        LinearLayout l=sheet("标签页   "+b.tabs.size()+" / 8","空间 "+slot+"  ·  "+label(slot));
        for(Browser.Tab t:b.tabs.values()){
            LinearLayout r=row(false);
            TextView item=button((b.active==t?"●  ":"")+(t.agent?"AI  ":"")+t.id+"   "+t.title,t==b.active?BLUE:INK,BG,()->{dismiss();b.show(t);});
            item.setGravity(Gravity.CENTER_VERTICAL);item.setSingleLine();item.setEllipsize(TextUtils.TruncateAt.END);weight(r,item,50,2);
            r.addView(button("×",RED,BG,()->{b.close(t);tabs();}),dp(46),dp(50));full(l,r,54,7);
        }
        primary(l,"＋ 新建标签页",()->{dismiss();if(b.open(HOME,false,true)==null)toast("当前空间最多 8 个标签页");});
        option(l,"切换工作空间",this::spaces);
    }
    void menu(){
        LinearLayout l=sheet("浏览器","Orbit 0.1.0  ·  Android "+Build.VERSION.RELEASE+"  ·  空间 "+slot);
        LinearLayout r=row(false);
        weight(r,button("前进",BLUE,SOFT,()->{dismiss();if(b.active.web!=null&&b.active.web.canGoForward())b.active.web.goForward();}),46,2);
        weight(r,button("刷新",BLUE,SOFT,()->{dismiss();mount();b.active.web.reload();}),46,2);
        weight(r,button("复制链接",BLUE,SOFT,()->{dismiss();if(b.active.url!=null)copy("网址",b.active.url,false);}),46,2);full(l,r,48,15);
        option(l,"添加书签",()->{if(b.active.url==null||b.active.url.startsWith(HOME))toast("请先打开外部网站");else {b.history("marks",b.active);toast("已加入书签");}dismiss();});
        option(l,"我的书签",()->records("marks"));option(l,"浏览历史",()->records("history"));
        option(l,"网页内查找",()->{dismiss();EditText q=input("要查找的文字","");
            new AlertDialog.Builder(this).setView(q).setTitle("查找").setPositiveButton("查找",(d,w)->b.active.web.findAllAsync(q.getText().toString())).show();});
        option(l,"工作空间",this::spaces);option(l,"操作日志",this::events);option(l,"自动化体验",()->{dismiss();navigate(DEMO);});
        option(l,"清除此空间的网站数据",this::clearData).setTextColor(RED);
    }
    void records(String key){
        LinearLayout l=sheet(key.equals("marks")?"我的书签":"浏览历史","只保留当前空间最近 100 条，链接不保存查询参数。");
        try{
            JSONArray arr=new JSONArray(prefs().getString(key,"[]"));
            if(arr.length()==0)full(l,text("暂无记录",15,GRAY,false),60,8);
            else{
                for(int i=0;i<arr.length();i++){
                    JSONObject it=arr.getJSONObject(i);String url=it.getString("url");
                    option(l,it.optString("title")+"\n"+url,()->{dismiss();navigate(url);});
                }
                option(l,"清空本列表",()->new AlertDialog.Builder(this).setMessage("确认清空？")
                    .setPositiveButton("清空",(d,w)->{prefs().edit().remove(key).apply();records(key);}).setNegativeButton("取消",null).show()).setTextColor(RED);
            }
        }catch(Exception ignored){}
    }
    void clearData(){
        new AlertDialog.Builder(this).setTitle("清除网站数据？").setMessage("将关闭本空间标签页并清除 Cookie、网页存储、缓存和历史记录。书签会保留。")
        .setNegativeButton("取消",null).setPositiveButton("清除",(d,w)->{
            b.pause(true);dismiss();b.active.ensure();b.active.web.clearCache(true);
            for(Browser.Tab t:b.tabs.values())t.destroy();b.tabs.clear();b.active=null;
            prefs().edit().remove("history").apply();WebStorage.getInstance().deleteAllData();
            CookieManager.getInstance().removeAllCookies(v->CookieManager.getInstance().flush());
            b.open(HOME,false,true);toast("已清除并暂停自动化");
        }).show();
    }
    void events(){
        LinearLayout l=sheet("操作日志","仅记录本次运行的操作类型，不记录表单内容。");
        for(String s:b.events)full(l,text(s,14,INK,false),-2,13);
        if(b.events.isEmpty())full(l,text("暂无操作",15,GRAY,false),50,6);
    }
    void bridge(){
        Bundle cfg=Router.control("get",0);boolean live=cfg.getBoolean("live");int port=cfg.getInt("port");
        LinearLayout l=sheet("MCP 服务","仅监听本机。开启后，持有令牌的客户端可访问所有未暂停空间的页面文字、标签与截图请求。请只连接信任的客户端。");
        full(l,text(live?"●  服务运行中   ·   "+cfg.getInt("requests")+" 次工具调用":"○  服务已关闭",15,live?GREEN:GRAY,true),36,10);
        if(!cfg.getString("notice","").isEmpty())full(l,text(cfg.getString("notice"),14,RED,false),-2,4);
        String endpoint="http://127.0.0.1:"+port+"/mcp";
        option(l,endpoint+"   · 复制",()->copy("地址",endpoint,false));
        option(l,"复制访问令牌",()->copy("令牌",cfg.getString("token"),true));
        primary(l,live?"停止服务":"开启本机服务",()->{
            if(!live&&Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED){
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},43);return;
            }
            changeService(!live);
        });
        option(l,"连接电脑与 Skill",()->new AlertDialog.Builder(this).setTitle("通过 USB 连接").setMessage(
            "1. 在可信电脑启用并授权 ADB，运行\n\nadb forward tcp:"+port+" tcp:"+port+
            "\n\n2. 将令牌保存到电脑的 ORBIT_TOKEN 环境变量，勿发到聊天。\n\n3. 在 MCP 客户端使用上方地址，或运行 Skill 中的 orbit.py doctor。改端口后同步设置 ORBIT_PORT。")
            .setPositiveButton("复制命令",(d,w)->copy("命令","adb forward tcp:"+port+" tcp:"+port,false)).setNegativeButton("关闭",null).show());
        if(!live)option(l,"端口设置    "+port,()->{
            EditText e=input("1024–65535",String.valueOf(port));e.setInputType(InputType.TYPE_CLASS_NUMBER);
            new AlertDialog.Builder(this).setTitle("本机端口").setView(e).setPositiveButton("保存",(d,w)->{
                try{int p=Integer.parseInt(e.getText().toString());if(p<1024||p>65535)throw new NumberFormatException();
                    Router.control("port",p);bridge();}catch(Exception ex){toast("请输入 1024 到 65535");}
            }).show();
        });
        option(l,"重置令牌",()->new AlertDialog.Builder(this).setMessage("重置后，旧令牌无法再发起调用。")
            .setPositiveButton("重置",(d,w)->{Router.control("rotate",0);bridge();}).setNegativeButton("取消",null).show()).setTextColor(RED);
    }
    void changeService(boolean start){
        try{
            Intent i=new Intent(this,McpService.class);
            if(start)startForegroundService(i);else stopService(i);
            dismiss();handler.postDelayed(()->{if(foreground&&!isFinishing())bridge();},800);
        }catch(RuntimeException e){toast("服务切换失败，请保持应用在前台");}
    }
    @Override public void onRequestPermissionsResult(int request,String[] p,int[] results){
        super.onRequestPermissionsResult(request,p,results);if(request==43)changeService(true);
    }
    void confirmAction(String op,Browser.Tab t,JSONObject args,CompletableFuture<JSONObject> result,Runnable run){
        String what=op+"   "+clip(args.optString("target",""),80);
        if(args.has("value"))what+="\n输入内容    "+clip(args.optString("value"),120);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("允许本次网页操作？")
            .setMessage(Uri.parse(t.web.getUrl()).getHost()+"\n\n"+what+"\n\n只允许你了解的操作。登录、支付和删除请手动完成。")
            .setPositiveButton("允许一次",(dialog,w)->{if(foreground&&b.active==t)run.run();else result.complete(err("Not in foreground"));})
            .setNegativeButton("拒绝",(dialog,w)->result.complete(err("Denied by user")))
            .setNeutralButton("接管",(dialog,w)->{b.pause(true);result.complete(err("USER_CONTROL"));})
            .setOnCancelListener(dialog->result.complete(err("Cancelled by user"))).show();
        d.getButton(DialogInterface.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        handler.postDelayed(()->{if(d.isShowing()){d.dismiss();result.complete(err("Approval timed out"));}},30000);
    }
    boolean chooseFile(ValueCallback<Uri[]> cb){
        if(fileCallback!=null)fileCallback.onReceiveValue(null);fileCallback=cb;
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),18);return true;}
        catch(Exception e){fileCallback=null;return false;}
    }
    @Override protected void onActivityResult(int req,int code,Intent data){
        super.onActivityResult(req,code,data);
        if(req==18&&fileCallback!=null){
            Uri uri=code==RESULT_OK&&data!=null?data.getData():null;
            fileCallback.onReceiveValue(uri!=null&&"content".equals(uri.getScheme())?new Uri[]{uri}:null);fileCallback=null;
        }
    }
    void download(String u,String ua,String cd,String mime){
        String name=URLUtil.guessFileName(u,cd,mime).replaceAll("[\\\\/\\p{Cntrl}]","_");
        new AlertDialog.Builder(this).setTitle("保存到下载目录？").setMessage(Uri.parse(u).getHost()+"\n"+name)
        .setNegativeButton("取消",null).setPositiveButton("下载",(d,w)->{
            try{
                DownloadManager.Request req=new DownloadManager.Request(Uri.parse(u)).setTitle(name).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,name);
                getSystemService(DownloadManager.class).enqueue(req);toast("已交给系统下载");
            }catch(Exception e){toast("无法发起下载");}
        }).show();
    }
    void demo(Browser.Tab tab){
        if(b.paused){toast("当前是手动模式，请先恢复");return;}
        if(b.busy.get()){toast("当前空间正忙");return;}
        int rev=b.revision;
        new Thread(()->{
            String[] ops={"fill","select","click"};
            String[] target={"#name","#days","#make"},value={"郑州","2",""};
            for(int i=0;i<3;i++){
                if(b.revision!=rev||b.active!=tab||!DEMO.equals(tab.url))return;
                JSONObject r=b.call(ops[i],obj("tab",tab.id,"target",target[i],"value",value[i]));
                if(r.has("error")){handler.post(()->toast(r.optString("error")));return;}
                SystemClock.sleep(430);
            }
        },"Local demo").start();
    }
}
