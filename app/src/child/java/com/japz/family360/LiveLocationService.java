package com.japz.family360;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import com.google.firebase.auth.*;
import com.google.firebase.database.*;
import java.util.*;

public final class LiveLocationService extends Service implements LocationListener {
    private static final String CHANNEL="japz_live_location";
    private static final int NOTIFICATION=706;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private DatabaseReference link,ref,connection;
    private ValueEventListener linkListener,connectionListener;
    private LocationManager manager;
    private String child="",parent="";
    private boolean running=false,linked=false,online=false,armed=false,requested=false,pending=false,wasOnline=false;
    private long until,elapsedEnd,lastSent=0;
    private final Runnable tick=new Runnable(){public void run(){if(!running)return;if(!visible()||!permission()||SystemClock.elapsedRealtime()>=elapsedEnd){stopSelf();return;}if(armed)getSharedPreferences("live_location_status",0).edit().putLong("heartbeat",System.currentTimeMillis()).apply();handler.postDelayed(this,3000);}};
    boolean permission(){return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    boolean visible(){NotificationManager n=getSystemService(NotificationManager.class);NotificationChannel c=n.getNotificationChannel(CHANNEL);return n.areNotificationsEnabled()&&c!=null&&c.getImportance()!=NotificationManager.IMPORTANCE_NONE;}
    Notification notice(String text){
        Intent stop=new Intent(this,LiveLocationService.class).setAction("stop");
        Intent open=new Intent(this,MainActivity.class);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("JAPZ live location sharing").setContentText(text).setOngoing(true).setContentIntent(PendingIntent.getActivity(this,706,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Stop sharing",PendingIntent.getService(this,707,stop,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).build()).build();
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if("stop".equals(intent==null?null:intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        NotificationManager n=getSystemService(NotificationManager.class);n.createNotificationChannel(new NotificationChannel(CHANNEL,"Live location sharing",NotificationManager.IMPORTANCE_LOW));
        try{startForeground(NOTIFICATION,notice("Starting a one-hour sharing session"));}catch(Exception e){stopSelf();return START_NOT_STICKY;}
        FirebaseUser u=FirebaseAuth.getInstance().getCurrentUser();
        parent=intent==null?"":intent.getStringExtra("parent");
        if(u==null||!u.isAnonymous()||parent==null||!parent.matches("[A-Za-z0-9_-]{20,128}")||!permission()||!visible()){stopSelf();return START_NOT_STICKY;}
        child=u.getUid();until=System.currentTimeMillis()+3600000L;elapsedEnd=SystemClock.elapsedRealtime()+3600000L;running=true;
        FirebaseDatabase db=FirebaseDatabase.getInstance();ref=db.getReference("liveLocations").child(child).child(parent);link=db.getReference("links").child(child);connection=db.getReference(".info/connected");
        linkListener=new ValueEventListener(){public void onDataChange(DataSnapshot d){if(!running)return;linked=parent.equals(d.getValue(String.class));if(!linked){stopSelf();return;}arm();}public void onCancelled(DatabaseError e){stopSelf();}};
        connectionListener=new ValueEventListener(){public void onDataChange(DataSnapshot d){if(!running)return;online=Boolean.TRUE.equals(d.getValue(Boolean.class));if(!online&&wasOnline){stopSelf();return;}if(online){wasOnline=true;arm();}}public void onCancelled(DatabaseError e){stopSelf();}};
        link.addValueEventListener(linkListener);connection.addValueEventListener(connectionListener);handler.post(tick);return START_NOT_STICKY;
    }
    void arm(){
        if(!running||!linked||!online||armed||requested)return;requested=true;
        // Remove the last position on unexpected disconnect. Do not start until this is registered.
        ref.onDisconnect().removeValue().addOnCompleteListener(t->{if(!running)return;if(!t.isSuccessful()||!online){stopSelf();return;}armed=true;requestFixes();});
    }
    @SuppressWarnings("MissingPermission") void requestFixes(){
        if(!permission()||!visible()){stopSelf();return;}manager=getSystemService(LocationManager.class);boolean any=false;
        try{for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}){if(!manager.isProviderEnabled(provider))continue;try{manager.requestLocationUpdates(provider,15000L,0f,this,Looper.getMainLooper());any=true;}catch(Exception ignored){}}}catch(Exception ignored){}
        if(!any){stopSelf();return;}
        getSharedPreferences("live_location_status",0).edit().putString("parent",parent).putLong("until",until).putLong("heartbeat",System.currentTimeMillis()).apply();
        getSystemService(NotificationManager.class).notify(NOTIFICATION,notice("Sharing with your linked parent • Stop anytime"));
    }
    @Override public void onLocationChanged(Location l){
        if(!running||!linked||!online||!armed||!permission()||!visible()||pending||l==null)return;
        long now=SystemClock.elapsedRealtime(),wall=System.currentTimeMillis();if(now>=elapsedEnd||wall>=until){stopSelf();return;}if(lastSent>0&&now-lastSent<15000L)return;
        if(l.getTime()<wall-120000L||l.getTime()>wall+10000L||!l.hasAccuracy()||l.getAccuracy()<0||l.getAccuracy()>100000)return;
        Map<String,Object> v=new HashMap<>();v.put("lat",l.getLatitude());v.put("lon",l.getLongitude());v.put("accuracy",(double)l.getAccuracy());v.put("fixAt",l.getTime());v.put("updatedAt",ServerValue.TIMESTAMP);v.put("expiresAt",until);
        pending=true;lastSent=now;ref.setValue(v).addOnCompleteListener(t->{pending=false;if(!t.isSuccessful()&&running)stopSelf();});
    }
    @Override public void onProviderEnabled(String provider){}
    @Override public void onProviderDisabled(String provider){}
    @Override public void onStatusChanged(String provider,int status,Bundle extras){}
    @Override public void onDestroy(){
        running=false;getSharedPreferences("live_location_status",0).edit().clear().apply();handler.removeCallbacksAndMessages(null);if(manager!=null)try{manager.removeUpdates(this);}catch(Exception ignored){}
        if(link!=null&&linkListener!=null)link.removeEventListener(linkListener);if(connection!=null&&connectionListener!=null)connection.removeEventListener(connectionListener);
        if(ref!=null){ref.removeValue();}stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
