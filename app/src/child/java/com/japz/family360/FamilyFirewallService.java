package com.japz.family360;

import android.app.*;
import android.content.*;
import android.net.VpnService;
import android.os.*;
import com.google.firebase.auth.*;
import com.google.firebase.database.*;
import java.io.*;
import java.util.*;

public final class FamilyFirewallService extends VpnService {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private DatabaseReference linkRef,policyRef,connectionRef;
    private ValueEventListener linkListener,policyListener,connectionListener;
    private boolean running=false,linked=false,online=false,filterEnabled=true;
    private String child="",parent="";
    private Set<String> desired=new HashSet<>(),applied=new HashSet<>();
    private ParcelFileDescriptor tunnel;
    private Thread reader;
    private static final String CHANNEL="japz_local_filter";
    private final Runnable tick=new Runnable(){public void run(){if(!running)return;try{refresh();}catch(Exception e){closeTunnel();notice("Filter unavailable • no app traffic blocked");}handler.postDelayed(this,3000);}};
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if("stop".equals(intent==null?null:intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"JAPZ internet filter",NotificationManager.IMPORTANCE_LOW));
        try{startForeground(704,notification("Starting local app filter"));}catch(Exception ex){stopSelf();return START_NOT_STICKY;}
        FirebaseUser u=FirebaseAuth.getInstance().getCurrentUser();parent=getSharedPreferences("family_control",0).getString("vpn_parent","");
        if(u==null||!u.isAnonymous()||!parent.matches("[A-Za-z0-9_-]{20,128}")){stopSelf();return START_NOT_STICKY;}
        child=u.getUid();running=true;DatabaseReference db=FirebaseDatabase.getInstance().getReference();
        connectionRef=FirebaseDatabase.getInstance().getReference(".info/connected");connectionListener=new ValueEventListener(){public void onDataChange(DataSnapshot s){online=Boolean.TRUE.equals(s.getValue(Boolean.class));if(!online)closeTunnel();}public void onCancelled(DatabaseError e){online=false;closeTunnel();}};connectionRef.addValueEventListener(connectionListener);
        linkRef=db.child("links").child(child);linkListener=new ValueEventListener(){public void onDataChange(DataSnapshot s){
            linked=parent.equals(s.getValue(String.class));if(!linked){stopSelf();return;}
            if(policyRef!=null)return;
            policyRef=db.child("controls").child(child).child(parent);policyListener=new ValueEventListener(){public void onDataChange(DataSnapshot data){desired.clear();filterEnabled=!Boolean.FALSE.equals(data.child("internetEnabled").getValue(Boolean.class));for(DataSnapshot x:data.child("internet").getChildren()){String k=x.getKey();if(k!=null&&Boolean.TRUE.equals(x.getValue(Boolean.class)))desired.add(k.replace('~','.'));}refresh();}public void onCancelled(DatabaseError e){desired.clear();closeTunnel();}};policyRef.addValueEventListener(policyListener);
        }public void onCancelled(DatabaseError e){stopSelf();}};linkRef.addValueEventListener(linkListener);
        handler.post(tick);return START_NOT_STICKY;
    }
    Notification notification(String text){
        Intent open=new Intent(this,MainActivity.class);
        Intent stop=new Intent(this,FamilyFirewallService.class).setAction("stop");
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_lock).setContentTitle("JAPZ internet filter").setContentText(text).setOngoing(true).setContentIntent(PendingIntent.getActivity(this,4,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Stop filter",PendingIntent.getService(this,5,stop,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT)).build()).build();
    }
    void notice(String text){getSystemService(NotificationManager.class).notify(704,notification(text));}
    void refresh(){
        if(!running)return;
        NotificationManager nm=getSystemService(NotificationManager.class);
        if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE||!parent.equals(getSharedPreferences("family_control",0).getString("vpn_parent",""))){stopSelf();return;}
        if(!linked||!online){closeTunnel();notice("Waiting for connection • filter inactive");return;}
        if(!filterEnabled){closeTunnel();notice("Internet filtering paused by parent");return;}
        Set<String> selected=new HashSet<>(desired);selected.retainAll(FamilyControlService.eligibleApps(this).keySet());
        if(selected.isEmpty()){closeTunnel();notice("No apps selected • internet allowed");return;}
        if(tunnel!=null&&selected.equals(applied))return;
        closeTunnel();
        try{
            Builder b=new Builder().setSession("JAPZ selected app filter").addAddress("10.89.0.1",32).addRoute("0.0.0.0",0).addAddress("fd89:abcd::1",128).addRoute("::",0).setBlocking(true);
            int count=0;for(String pkg:selected){try{b.addAllowedApplication(pkg);count++;}catch(android.content.pm.PackageManager.NameNotFoundException ignored){}}
            // Never establish a tunnel without at least one allowed target: that would route the entire device.
            if(count==0)return;
            ParcelFileDescriptor fd=b.establish();if(fd==null){notice("VPN permission unavailable");return;}
            tunnel=fd;applied=selected;
            reader=new Thread(()->{try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){byte[] discard=new byte[32768];while(in.read(discard)!=-1){/* Discard only. No packet parsing, storage, forwarding or logging. */}}catch(IOException ignored){}finally{handler.post(()->{if(tunnel==fd){tunnel=null;applied.clear();if(running)notice("Filter interrupted • retrying");}});}},"japz-local-discard");reader.start();notice("Internet blocked for "+count+" selected app(s)");
        }catch(Exception e){closeTunnel();notice("VPN unavailable • no app traffic blocked");}
    }
    void closeTunnel(){ParcelFileDescriptor fd=tunnel;tunnel=null;applied.clear();if(fd!=null)try{fd.close();}catch(IOException ignored){}if(reader!=null){reader.interrupt();reader=null;}}
    @Override public void onRevoke(){stopSelf();super.onRevoke();}
    @Override public void onDestroy(){running=false;handler.removeCallbacksAndMessages(null);closeTunnel();if(linkRef!=null&&linkListener!=null)linkRef.removeEventListener(linkListener);if(policyRef!=null&&policyListener!=null)policyRef.removeEventListener(policyListener);if(connectionRef!=null&&connectionListener!=null)connectionRef.removeEventListener(connectionListener);stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
