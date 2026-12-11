package com.japz.family360;

import android.accessibilityservice.AccessibilityService;
import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import com.google.firebase.auth.*;
import com.google.firebase.database.*;
import java.util.*;

public final class FamilyControlService extends AccessibilityService {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private DatabaseReference linkRef, policyRef, connectionRef;
    private ValueEventListener connectionListener;
    private boolean online=false;
    private ValueEventListener linkListener, policyListener;
    private String child="", parent="", foreground="";
    private boolean linked=false, ready=false, alive=false, reportPending=false;
    private DataSnapshot policy;
    private long lastReport=0,lastHome=0,lastPolicyAt=0;
    private Integer lastBrightness,lastVolume;
    private final Map<String,String> apps=new HashMap<>();
    private final Map<String,Long> firstInstalled=new HashMap<>();
    private final Map<String,Long> usage=new HashMap<>();
    private long totalMs=0;
    private long lastCatalog=0, lastInventory=0;
    private String lastInventorySignature="";
    private boolean inventoryPending=false;
    private static final String CHANNEL="family_control";
    private final Runnable tick=new Runnable(){public void run(){if(!alive)return;try{sync();}catch(Exception ignored){ready=false;}handler.postDelayed(this,3000);}};
    @Override protected void onServiceConnected(){
        super.onServiceConnected();if(BuildConfig.IS_PARENT){disableSelf();return;}
        alive=true;NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Visible family controls",NotificationManager.IMPORTANCE_LOW));
        connectionRef=FirebaseDatabase.getInstance().getReference(".info/connected");connectionListener=new ValueEventListener(){public void onDataChange(DataSnapshot s){online=Boolean.TRUE.equals(s.getValue(Boolean.class));}public void onCancelled(DatabaseError e){online=false;}};connectionRef.addValueEventListener(connectionListener);
        handler.post(tick);
    }
    boolean enabled(){
        return alive&&getSystemService(NotificationManager.class).areNotificationsEnabled()&&getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL)!=null&&getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    void sync(){
        FirebaseUser u=FirebaseAuth.getInstance().getCurrentUser();
        String agreed=getSharedPreferences("family_control",0).getString("parent","");
        if(!enabled()||u==null||!u.isAnonymous()||!agreed.matches("[A-Za-z0-9_-]{20,128}")){
            detach();getSystemService(NotificationManager.class).cancel(702);return;
        }
        if(!u.getUid().equals(child)||!agreed.equals(parent)){
            detach();child=u.getUid();parent=agreed;attach();
        }
        Notification.Builder n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_lock).setContentTitle("JAPZ Family Controls").setContentText("Visible family controls are enabled. Tap for settings.").setOngoing(true).setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        getSystemService(NotificationManager.class).notify(702,n.build());
        if(!linked||!ready)return;
        long now=SystemClock.elapsedRealtime();
        if(now-lastCatalog>10000||apps.isEmpty()){catalog();lastCatalog=now;}
        if(online&&permitted()&&parent.equals(getSharedPreferences("family_control",0).getString("inventory_parent",""))&&(lastInventory==0||now-lastInventory>=60000)){lastInventory=now;sendInventory();}
        boolean measured=measure();
        applyDevice();
        if(measured)enforce(foreground);
        if(now-lastReport>60000||lastReport==0){lastReport=now;report(measured);}
    }
    void attach(){
        final String id=child,p=parent;
        linkRef=FirebaseDatabase.getInstance().getReference("links").child(id);
        linkListener=new ValueEventListener(){public void onDataChange(DataSnapshot d){
            if(linkListener!=this)return;linked=p.equals(d.getValue(String.class));if(!linked){detachPolicy();return;}
            if(policyRef!=null)return;
            policyRef=FirebaseDatabase.getInstance().getReference("controls").child(id).child(p);
            policyListener=new ValueEventListener(){public void onDataChange(DataSnapshot s){if(policyListener==this){policy=s;ready=true;lastPolicyAt=SystemClock.elapsedRealtime();}}public void onCancelled(DatabaseError e){if(policyListener==this){ready=false;policy=null;}}};policyRef.addValueEventListener(policyListener);
        }public void onCancelled(DatabaseError e){if(linkListener==this){linked=false;detachPolicy();}}};linkRef.addValueEventListener(linkListener);
    }
    void detachPolicy(){if(policyRef!=null&&policyListener!=null)policyRef.removeEventListener(policyListener);policyRef=null;policyListener=null;policy=null;ready=false;lastBrightness=null;lastVolume=null;}
    void detach(){if(linkRef!=null&&linkListener!=null)linkRef.removeEventListener(linkListener);linkRef=null;linkListener=null;detachPolicy();linked=false;child="";parent="";lastReport=0;apps.clear();firstInstalled.clear();lastCatalog=0;lastInventory=0;lastInventorySignature="";inventoryPending=false;}
    void catalog(){apps.clear();apps.putAll(eligibleApps(this));firstInstalled.clear();for(String pkg:apps.keySet())try{firstInstalled.put(pkg,getPackageManager().getPackageInfo(pkg,0).firstInstallTime);}catch(Exception ignored){}}
    static Map<String,String> eligibleApps(Context context){
        PackageManager pm=context.getPackageManager();Map<String,String> result=new HashMap<>();Set<String> excluded=new HashSet<>();
        excluded.add(context.getPackageName());excluded.add("com.japz.family360.parent");excluded.add("com.android.settings");excluded.add("com.android.systemui");
        for(Intent i:new Intent[]{new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),new Intent(Intent.ACTION_DIAL,android.net.Uri.parse("tel:")),new Intent(Intent.ACTION_SENDTO,android.net.Uri.parse("smsto:"))})for(ResolveInfo r:pm.queryIntentActivities(i,0))if(r.activityInfo!=null)excluded.add(r.activityInfo.packageName);
        for(ResolveInfo r:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            if(r.activityInfo==null)continue;ApplicationInfo a=r.activityInfo.applicationInfo;String pkg=a.packageName;
            if(excluded.contains(pkg)||(a.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0||!pkg.matches("[A-Za-z0-9_.]+")||pkg.length()>180)continue;
            if(pkg.toLowerCase(Locale.ROOT).matches(".*(emergency|dialer|telecom|contacts|permissioncontroller|medical|health|sos).*"))continue;
            String name=r.loadLabel(pm).toString();result.put(pkg,name.substring(0,Math.min(100,name.length())));if(result.size()>=600)break;
        }return result;
    }
    void sendInventory(){
        if(inventoryPending)return;
        final String id=child,p=parent;final Set<String> eligiblePackages=new HashSet<>(apps.keySet());inventoryPending=true;
        new Thread(()->{try{PackageManager pm=getPackageManager();
        ArrayList<ApplicationInfo> all=new ArrayList<>(pm.getInstalledApplications(0));
        all.sort((a,b)->a.packageName.compareTo(b.packageName));
        StringBuilder sig=new StringBuilder();Map<String,Object> entries=new LinkedHashMap<>();int count=0;
        for(ApplicationInfo ai:all){
            String pkg=ai.packageName;if(pkg==null||!pkg.matches("[A-Za-z0-9_.]+")||pkg.length()>180)continue;
            if(count++>=1000)break;
            boolean eligible=eligiblePackages.contains(pkg);String name=pm.getApplicationLabel(ai).toString();name=name.substring(0,Math.min(100,name.length()));
            long lastUpdate=0,first=0;try{PackageInfo pi=pm.getPackageInfo(pkg,0);lastUpdate=pi.lastUpdateTime;first=pi.firstInstallTime;}catch(Exception ignored){}
            sig.append(pkg).append('|').append(name).append('|').append(eligible).append('|').append(lastUpdate).append(';');
            Map<String,Object> row=new HashMap<>();row.put("name",name);row.put("controllable",eligible);row.put("system",(ai.flags&ApplicationInfo.FLAG_SYSTEM)!=0);if(eligible&&first>0)row.put("firstInstalledAt",first);
            try{android.graphics.drawable.Drawable d=pm.getApplicationIcon(ai);android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888);d.setBounds(0,0,32,32);d.draw(new android.graphics.Canvas(bitmap));java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);String icon=android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP);if(icon.length()<=8192)row.put("icon",icon);bitmap.recycle();}catch(Exception ignored){}
            entries.put(pkg.replace('.','~'),row);
        }
        String signature=sig.toString();Map<String,Object> eligibleNow=new HashMap<>();for(Map.Entry<String,Object> e:entries.entrySet()){Map<?,?> row=(Map<?,?>)e.getValue();if(Boolean.TRUE.equals(row.get("controllable")))eligibleNow.put(e.getKey(),row.get("name"));}
        Map<String,Object> payload=new HashMap<>();payload.put("apps",entries);payload.put("updatedAt",ServerValue.TIMESTAMP);
        handler.post(()->{if(!id.equals(child)||!p.equals(parent))return;if(signature.equals(lastInventorySignature)||!permitted()||!p.equals(getSharedPreferences("family_control",0).getString("inventory_parent",""))){inventoryPending=false;return;}FirebaseDatabase.getInstance().getReference("installedApps").child(id).child(p).setValue(payload).addOnCompleteListener(t->{if(id.equals(child)&&p.equals(parent)){inventoryPending=false;if(t.isSuccessful()){lastInventorySignature=signature;reportAppChanges(id,p,eligibleNow);}}});});}catch(Exception e){handler.post(()->{if(id.equals(child)&&p.equals(parent))inventoryPending=false;});}},"installed-app-catalog").start();
    }
    void reportAppChanges(String id,String p,Map<String,Object> now){
        if(!permitted()||!id.equals(child)||!p.equals(parent))return;
        android.content.SharedPreferences prefs=getSharedPreferences("app_change_baseline",0);String key=id+"_"+p;
        org.json.JSONObject current=new org.json.JSONObject(now);String previous=prefs.getString(key,null);
        if(previous==null){prefs.edit().putString(key,current.toString()).apply();return;}
        try{org.json.JSONObject old=new org.json.JSONObject(previous);Map<String,Object> changes=new HashMap<>();
            for(String pkg:now.keySet())if(!old.has(pkg)){Map<String,Object> item=new HashMap<>();item.put("name",now.get(pkg));item.put("type","installed");changes.put(pkg,item);}
            java.util.Iterator<String> keys=old.keys();while(keys.hasNext()){String pkg=keys.next();if(!now.containsKey(pkg)){Map<String,Object> item=new HashMap<>();item.put("name",old.getString(pkg));item.put("type","removed");changes.put(pkg,item);}}
            if(changes.isEmpty()){prefs.edit().putString(key,current.toString()).apply();return;}
            Map<String,Object> payload=new HashMap<>();payload.put("apps",changes);payload.put("updatedAt",ServerValue.TIMESTAMP);
            FirebaseDatabase.getInstance().getReference("appChanges").child(id).child(p).setValue(payload).addOnCompleteListener(t->{if(t.isSuccessful())prefs.edit().putString(key,current.toString()).apply();else lastInventorySignature="";});
        }catch(Exception e){prefs.edit().putString(key,current.toString()).apply();}
    }
    boolean measure(){
        AppOpsManager ops=getSystemService(AppOpsManager.class);if(ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())!=AppOpsManager.MODE_ALLOWED){usage.clear();totalMs=0;return false;}
        Calendar c=Calendar.getInstance();c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
        Map<String,UsageStats> stats=getSystemService(UsageStatsManager.class).queryAndAggregateUsageStats(c.getTimeInMillis(),System.currentTimeMillis());
        usage.clear();totalMs=0;if(stats==null)return false;
        for(String pkg:apps.keySet()){UsageStats x=stats.get(pkg);long ms=x==null?0:Math.max(0,x.getTotalTimeInForeground());usage.put(pkg,ms);totalMs+=ms;}return true;
    }
    Long number(DataSnapshot d){try{return d.getValue(Long.class);}catch(Exception e){return null;}}
    boolean permitted(){return online&&linked&&ready&&policy!=null&&enabled()&&parent.equals(getSharedPreferences("family_control",0).getString("parent",""));}
    void enforce(String pkg){
        if(!permitted()||!apps.containsKey(pkg)||!usage.containsKey(pkg))return;
        if(Boolean.FALSE.equals(policy.child("familyEnabled").getValue(Boolean.class)))return;
        DataSnapshot a=policy.child("apps").child(pkg.replace('.','~'));
        Long limit=number(a.child("limit")),total=number(policy.child("total"));
        boolean block=Boolean.TRUE.equals(a.child("blocked").getValue(Boolean.class))||(limit!=null&&limit>=0&&usage.get(pkg)>=limit*60000L)||(total!=null&&total>=0&&totalMs>=total*60000L);
        Long first=firstInstalled.get(pkg),since=number(policy.child("reviewSince")),approved=number(policy.child("approvedInstalls").child(pkg.replace('.','~')));if(first!=null&&since!=null&&first>=since&&!first.equals(approved))block=true;
        if(Boolean.TRUE.equals(policy.child("bedtimeEnabled").getValue(Boolean.class))){Long start=number(policy.child("bedtimeStart")),end=number(policy.child("bedtimeEnd"));int st=start==null?1260:start.intValue(),en=end==null?420:end.intValue();Calendar c=Calendar.getInstance();int n=c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE);if(st!=en&&(st<en?n>=st&&n<en:n>=st||n<en))block=true;}
        long now=SystemClock.elapsedRealtime();if(block&&now-lastHome>2000){lastHome=now;performGlobalAction(GLOBAL_ACTION_HOME);android.widget.Toast.makeText(this,"Family screen-time limit reached",android.widget.Toast.LENGTH_SHORT).show();}
    }
    void applyDevice(){
        if(!permitted())return;
        Long b=number(policy.child("brightness")),v=number(policy.child("volume")),l=number(policy.child("lockAt"));
        try{if(b!=null&&b>=10&&b<=100&&Settings.System.canWrite(this)&&!Integer.valueOf(b.intValue()).equals(lastBrightness)){Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);if(Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,Math.max(26,(int)(b*255/100))))lastBrightness=b.intValue();}}catch(Exception ignored){}
        try{if(v!=null&&v>=0&&v<=100&&!Integer.valueOf(v.intValue()).equals(lastVolume)){AudioManager a=getSystemService(AudioManager.class);a.setStreamVolume(AudioManager.STREAM_MUSIC,(int)(v*a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)/100),0);lastVolume=v.intValue();}}catch(Exception ignored){}
        if(l!=null&&android.os.Build.VERSION.SDK_INT>=28&&Math.abs(System.currentTimeMillis()-l)<60000L){
            String k="lock_"+parent;android.content.SharedPreferences p=getSharedPreferences("family_control",0);if(l>p.getLong(k,0)){p.edit().putLong(k,l).apply();performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);}
        }
    }
    void report(boolean measured){
        if(reportPending||!permitted())return;reportPending=true;Map<String,Object> root=new HashMap<>(),items=new HashMap<>();
        for(String pkg:apps.keySet()){Map<String,Object> app=new HashMap<>();app.put("name",apps.get(pkg));app.put("minutes",Math.min(1440L,usage.getOrDefault(pkg,0L)/60000L));items.put(pkg.replace('.','~'),app);}
        root.put("apps",items);root.put("updatedAt",ServerValue.TIMESTAMP);root.put("state",measured?"Control service active; app usage available":"Usage access missing; app limits inactive");
        Map<String,Object> changes=new HashMap<>();changes.put("controlReports/"+child+"/"+parent,root);
        if(measured){Map<String,Object> m=new HashMap<>();m.put("minutes",Math.min(1440L,totalMs/60000L));m.put("updatedAt",ServerValue.TIMESTAMP);changes.put("status/"+child,m);}
        FirebaseDatabase.getInstance().getReference().updateChildren(changes).addOnCompleteListener(t->reportPending=false);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){if(event==null||event.getPackageName()==null)return;if(event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){foreground=event.getPackageName().toString();enforce(foreground);}}
    @Override public void onInterrupt(){ready=false;}
    @Override public void onDestroy(){alive=false;handler.removeCallbacksAndMessages(null);if(connectionRef!=null&&connectionListener!=null)connectionRef.removeEventListener(connectionListener);detach();getSystemService(NotificationManager.class).cancel(702);super.onDestroy();}
}
