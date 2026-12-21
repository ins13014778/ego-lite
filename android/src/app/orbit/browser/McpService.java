package app.orbit.browser;

import android.app.*;
import android.os.*;
import android.content.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Visible and explicitly started. No boot listener, remote network binding or automatic restart. */
public final class McpService extends Service {
    static volatile boolean live;
    static volatile String notice="";
    static final AtomicInteger calls=new AtomicInteger();
    private final ExecutorService pool=new ThreadPoolExecutor(1,7,20,TimeUnit.SECONDS,new SynchronousQueue<>());
    private volatile ServerSocket listener;
    private volatile boolean closing;
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null||"stop".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(listener!=null)return START_NOT_STICKY;
        int port=Router.control("get",0).getInt("port");
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("bridge","MCP 浏览器服务",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,0,new Intent(this,McpService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(this,"bridge").setSmallIcon(R.drawable.status).setContentTitle("Orbit · MCP 已开启")
            .setContentText("本机 127.0.0.1:"+port+" · 点击管理").setOngoing(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,"停止服务",stop).build()).build();
        startForeground(102,n);
        notice="";
        new Thread(()->serve(port),"Orbit listener").start();
        return START_NOT_STICKY;
    }
    private void serve(int port){
        try(ServerSocket server=new ServerSocket()){
            listener=server;
            server.setReuseAddress(true);server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),port),8);
            if(closing)return;
            live=true;
            while(!closing){
                Socket s=server.accept();
                try{
                    pool.execute(()->{
                        try(Socket client=s){
                            s.setSoTimeout(5000);
                            if(!closing)McpRequest.handle(client,port);
                        }catch(Exception ignored){}
                    });
                }catch(RejectedExecutionException e){s.close();}
            }
        }catch(IOException e){if(!closing){notice="端口不可用，请更换端口";stopSelf();}}
    }
    @Override public void onDestroy(){
        closing=true;live=false;pool.shutdownNow();
        try{if(listener!=null)listener.close();}catch(IOException ignored){}
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
