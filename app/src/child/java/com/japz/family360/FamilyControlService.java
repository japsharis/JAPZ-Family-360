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
    private boolean online=false,verifiedOnline=false,healthPending=false;
    private long disconnectedAt=0,lastHealth=0;
    private ValueEventListener linkListener, policyListener;
    private String child="", parent="", foreground="";
    private boolean linked=false, ready=false, alive=false, reportPending=false;
    private DataSnapshot policy;
    private long lastReport=0,lastHome=0,lastPolicyAt=0,lastLive=0,sessionStart=0,lastReconnect=0;
    private String syncError="",stage="starting";
    private String sessionApp="";private boolean livePending=false,livePublished=false,limitWasReached=false;
    private Integer lastBrightness,lastVolume;
    private final Map<String,String> apps=new HashMap<>();
    private final Map<String,Long> firstInstalled=new HashMap<>();
    private final Map<String,Long> usage=new HashMap<>();
    private long totalMs=0;
    private long lastCatalog=0, lastInventory=0;
    private String lastInventorySignature="";
    private boolean inventoryPending=false;
    private static final String CHANNEL="family_control";
    private final Runnable tick=new Runnable(){public void run(){if(!alive)return;try{stage="connection setup";ensureConnectionListener();stage="sync";sync();}catch(Exception e){recordFailure(stage,e);clearLimitDisplay();}finally{if(alive){handler.removeCallbacks(this);handler.postDelayed(this,3000);}}}};
    @Override protected void onServiceConnected(){
        super.onServiceConnected();if(BuildConfig.IS_PARENT){disableSelf();return;}
        alive=true;handler.removeCallbacks(tick);
        lifecycle("Android bound the service",true);diagnostic("Starting control service");
        handler.post(tick);
    }
    void ensureConnectionListener(){
        if(connectionRef!=null&&connectionListener!=null)return;
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Visible family controls",NotificationManager.IMPORTANCE_LOW));
        DatabaseReference ref=FirebaseDatabase.getInstance().getReference(".info/connected");
        ValueEventListener listener=new ValueEventListener(){public void onDataChange(DataSnapshot s){if(connectionListener!=this||!alive)return;boolean next=Boolean.TRUE.equals(s.getValue(Boolean.class));if(online&&!next)disconnectedAt=SystemClock.elapsedRealtime();if(next){disconnectedAt=0;lastHealth=0;}online=next;}public void onCancelled(DatabaseError e){if(connectionListener!=this)return;online=false;verifiedOnline=false;disconnectedAt=0;connectionRef=null;connectionListener=null;recordFailure("Firebase connection",new IllegalStateException("Connection listener cancelled"));}};
        connectionRef=ref;connectionListener=listener;
        try{ref.addValueEventListener(listener);}catch(Exception e){connectionRef=null;connectionListener=null;throw e;}
    }
    void lifecycle(String value,boolean bound){
        getSharedPreferences("control_diagnostic",0).edit().putString("lifecycle",value).putBoolean("bound",bound).putLong("lifecycleAt",System.currentTimeMillis()).putInt("diagnosticVersion",BuildConfig.VERSION_CODE).apply();
    }
    void recordFailure(String stage,Exception e){
        android.util.Log.e("JAPZControls","Failure in "+stage,e);
        syncError=stage+": "+e.getClass().getSimpleName();
        getSharedPreferences("control_diagnostic",0).edit().putString("lastError",syncError).putLong("lastErrorAt",System.currentTimeMillis()).apply();
        diagnostic(syncError);
    }
    boolean enabled(){
        return alive&&getSystemService(NotificationManager.class).areNotificationsEnabled()&&getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL)!=null&&getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    void sync(){
        stage="authentication";FirebaseUser u=FirebaseAuth.getInstance().getCurrentUser();
        String agreed=getSharedPreferences("family_control",0).getString("parent","");
        if(!enabled()||u==null||!u.isAnonymous()||!agreed.matches("[A-Za-z0-9_-]{20,128}")){
            detach();diagnostic(!enabled()?"Notifications disabled or service unavailable":u==null||!u.isAnonymous()?"Child sign-in unavailable":"Family controls not enabled by child");getSystemService(NotificationManager.class).cancel(702);return;
        }
        if(!u.getUid().equals(child)||!agreed.equals(parent)){
            detach();child=u.getUid();parent=agreed;attach();
        }
        stage="visible notification";Notification.Builder n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_lock).setContentTitle("JAPZ Family Controls").setContentText("Visible family controls are enabled. Tap for settings.").setOngoing(true).setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        getSystemService(NotificationManager.class).notify(702,n.build());
        stage="link and policy";if(!linked||!ready){clearLimitDisplay();diagnostic(!online?"Firebase offline":!syncError.isEmpty()?syncError:!linked?"Waiting for family link":"Waiting for control policy");long retryNow=SystemClock.elapsedRealtime();if(online&&retryNow-lastReconnect>=15000L){lastReconnect=retryNow;String id=child,p=parent;detach();child=id;parent=p;attach();}return;}
        long now=SystemClock.elapsedRealtime();
        stage="app catalog";if(lastCatalog==0||now-lastCatalog>60000){lastCatalog=now;catalog();}
        if(online&&permitted()&&parent.equals(getSharedPreferences("family_control",0).getString("inventory_parent",""))&&(lastInventory==0||now-lastInventory>=60000)){lastInventory=now;sendInventory();}
        stage="usage measurement";boolean measured=false;try{measured=measure();}catch(Exception e){usage.clear();totalMs=0;android.util.Log.w("JAPZControls","Usage measurement unavailable",e);}
        if(online&&linked&&ready)verifiedOnline=true;
        diagnostic(!online?(localPermitted()?"Offline • previously approved limits active temporarily":"Firebase offline • controls paused"):measured?"Connected • controls ready":"Usage access unavailable • app time limits inactive");
        stage="device commands";applyDevice();
        stage="app policy";updateLimitState();applyBedtimeLock();enforce(foreground);
        stage="cloud reports";
        if(now-lastLive>=5000||lastLive==0){lastLive=now;reportLive(measured);}
        if(now-lastReport>60000||lastReport==0){lastReport=now;report(measured);}
        if(online&&(now-lastHealth>=15000||lastHealth==0))sendHealth(measured);
    }
    void attach(){
        final String id=child,p=parent;
        linkRef=FirebaseDatabase.getInstance().getReference("links").child(id);
        linkListener=new ValueEventListener(){public void onDataChange(DataSnapshot d){
            if(linkListener!=this)return;linked=p.equals(d.getValue(String.class));if(!linked){detachPolicy();return;}
            if(policyRef!=null)return;
            policyRef=FirebaseDatabase.getInstance().getReference("controls").child(id).child(p);
            policyListener=new ValueEventListener(){public void onDataChange(DataSnapshot s){if(policyListener==this){policy=s;ready=true;syncError="";lastPolicyAt=SystemClock.elapsedRealtime();lastReport=0;handler.removeCallbacks(tick);handler.post(tick);}}public void onCancelled(DatabaseError e){if(policyListener==this){ready=false;policy=null;syncError="Control policy read failed ("+e.getCode()+")";diagnostic(syncError);}}};policyRef.addValueEventListener(policyListener);
        }public void onCancelled(DatabaseError e){if(linkListener==this){linked=false;detachPolicy();syncError="Family link read failed ("+e.getCode()+")";diagnostic(syncError);}}};linkRef.addValueEventListener(linkListener);
    }
    void detachPolicy(){verifiedOnline=false;disconnectedAt=0;if(policyRef!=null&&policyListener!=null)policyRef.removeEventListener(policyListener);policyRef=null;policyListener=null;policy=null;ready=false;lastBrightness=null;lastVolume=null;}
    void detach(){clearLive();syncError="";clearLimitDisplay();limitWasReached=false;sessionApp="";sessionStart=0;if(linkRef!=null&&linkListener!=null)linkRef.removeEventListener(linkListener);linkRef=null;linkListener=null;detachPolicy();linked=false;child="";parent="";lastReport=0;lastLive=0;lastHealth=0;apps.clear();usage.clear();totalMs=0;firstInstalled.clear();lastCatalog=0;lastInventory=0;lastInventorySignature="";inventoryPending=false;}
    void catalog(){apps.clear();apps.putAll(eligibleApps(this));firstInstalled.clear();for(String pkg:apps.keySet())try{firstInstalled.put(pkg,getPackageManager().getPackageInfo(pkg,0).firstInstallTime);}catch(Exception ignored){}}
    static Map<String,String> eligibleApps(Context context){
        PackageManager pm=context.getPackageManager();Map<String,String> result=new HashMap<>();Set<String> excluded=new HashSet<>();
        Collections.addAll(excluded,context.getPackageName(),"com.japz.family360.parent","com.japz.family360.child","com.android.settings","com.android.systemui","com.miui.securitycenter","com.miui.securityadd","com.miui.powerkeeper","com.miui.permcenter","com.android.packageinstaller","com.google.android.packageinstaller","com.google.android.permissioncontroller","com.android.permissioncontroller","com.google.android.gms","com.google.android.gsf","com.android.vending","com.xiaomi.mipicks","com.sec.android.app.samsungapps");
        // Never restrict installed input methods or accessibility providers.
        try{android.view.inputmethod.InputMethodManager im=context.getSystemService(android.view.inputmethod.InputMethodManager.class);if(im!=null)for(android.view.inputmethod.InputMethodInfo i:im.getInputMethodList())excluded.add(i.getPackageName());}catch(Exception ignored){}
        try{android.view.accessibility.AccessibilityManager am=context.getSystemService(android.view.accessibility.AccessibilityManager.class);if(am!=null)for(android.accessibilityservice.AccessibilityServiceInfo i:am.getInstalledAccessibilityServiceList()){android.content.pm.ResolveInfo ri=i.getResolveInfo();if(ri!=null&&ri.serviceInfo!=null)excluded.add(ri.serviceInfo.packageName);}}catch(Exception ignored){}
        try{android.app.admin.DevicePolicyManager dm=context.getSystemService(android.app.admin.DevicePolicyManager.class);if(dm!=null&&dm.getActiveAdmins()!=null)for(ComponentName admin:dm.getActiveAdmins())excluded.add(admin.getPackageName());}catch(Exception ignored){}
        try{android.telecom.TelecomManager tm=context.getSystemService(android.telecom.TelecomManager.class);if(tm!=null){String dialer=tm.getDefaultDialerPackage();if(dialer!=null)excluded.add(dialer);}}catch(Exception ignored){}
        try{String sms=android.provider.Telephony.Sms.getDefaultSmsPackage(context);if(sms!=null)excluded.add(sms);}catch(Exception ignored){}
        for(Intent i:new Intent[]{new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),new Intent(Intent.ACTION_DIAL,android.net.Uri.parse("tel:")),new Intent(Intent.ACTION_SENDTO,android.net.Uri.parse("smsto:"))})for(ResolveInfo r:pm.queryIntentActivities(i,0))if(r.activityInfo!=null)excluded.add(r.activityInfo.packageName);
        ArrayList<ResolveInfo> launchable=new ArrayList<>(pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
        launchable.sort((a,b)->{String x=a.activityInfo==null?"":a.activityInfo.packageName,y=b.activityInfo==null?"":b.activityInfo.packageName;return x.compareTo(y);});
        for(ResolveInfo r:launchable){
            if(r.activityInfo==null)continue;ApplicationInfo a=r.activityInfo.applicationInfo;String pkg=a.packageName;
            if(excluded.contains(pkg)||!a.enabled||!pkg.matches("[A-Za-z0-9_.]+")||pkg.length()>180)continue;
            if(pkg.toLowerCase(Locale.ROOT).matches(".*(emergency|dialer|telecom|contacts|permissioncontroller|medical|health|sos|accessibility|authenticator|credential|packageinstaller|securitycenter|devicepolicy|provision|systemui).*"))continue;
            String name=r.loadLabel(pm).toString();result.put(pkg,name.substring(0,Math.min(100,name.length())));if(result.size()>=600)break;
        }return result;
    }
    void sendInventory(){
        if(inventoryPending)return;
        final String id=child,p=parent;final Set<String> eligiblePackages=new HashSet<>(apps.keySet());inventoryPending=true;
        new Thread(()->{try{PackageManager pm=getPackageManager();
        ArrayList<ApplicationInfo> all=new ArrayList<>(pm.getInstalledApplications(0));
        all.sort((a,b)->{int cmp=Boolean.compare(eligiblePackages.contains(b.packageName),eligiblePackages.contains(a.packageName));return cmp!=0?cmp:a.packageName.compareTo(b.packageName);});
        StringBuilder sig=new StringBuilder();Map<String,Object> entries=new LinkedHashMap<>();int count=0;
        for(ApplicationInfo ai:all){
            String pkg=ai.packageName;if(pkg==null||!pkg.matches("[A-Za-z0-9_.]+")||pkg.length()>180)continue;
            if(count++>=1000)break;
            boolean eligible=eligiblePackages.contains(pkg);String name=pm.getApplicationLabel(ai).toString();name=name.substring(0,Math.min(100,name.length()));
            long lastUpdate=0,first=0;try{PackageInfo pi=pm.getPackageInfo(pkg,0);lastUpdate=pi.lastUpdateTime;first=pi.firstInstallTime;}catch(Exception ignored){}
            sig.append(pkg).append('|').append(name).append('|').append(eligible).append('|').append(lastUpdate).append(';');
            Map<String,Object> row=new HashMap<>();row.put("name",name);row.put("controllable",eligible);row.put("system",(ai.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0);if(eligible&&first>0)row.put("firstInstalledAt",first);
            try{android.graphics.drawable.Drawable d=pm.getApplicationIcon(ai);android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888);d.setBounds(0,0,32,32);d.draw(new android.graphics.Canvas(bitmap));java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);String icon=android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP);if(icon.length()<=8192)row.put("icon",icon);bitmap.recycle();}catch(Exception ignored){}
            entries.put(pkg.replace('.','~'),row);
        }
        String signature=sig.toString();Map<String,Object> eligibleNow=new HashMap<>();for(Map.Entry<String,Object> e:entries.entrySet()){Map<?,?> row=(Map<?,?>)e.getValue();if(Boolean.TRUE.equals(row.get("controllable")))eligibleNow.put(e.getKey(),row.get("name"));}
        Map<String,Object> payload=new HashMap<>();payload.put("apps",entries);payload.put("updatedAt",ServerValue.TIMESTAMP);
        handler.post(()->{if(!id.equals(child)||!p.equals(parent))return;if(signature.equals(lastInventorySignature)||!permitted()||!p.equals(getSharedPreferences("family_control",0).getString("inventory_parent",""))){inventoryPending=false;return;}FirebaseDatabase.getInstance().getReference("installedApps").child(id).child(p).setValue(payload).addOnCompleteListener(t->{if(id.equals(child)&&p.equals(parent)){inventoryPending=false;if(t.isSuccessful()){lastInventorySignature=signature;reportAppChanges(id,p,eligibleNow);}}});});}catch(Exception e){handler.post(()->{if(id.equals(child)&&p.equals(parent))inventoryPending=false;});}},"installed-app-catalog").start();
    }
    void reportAppChanges(String id,String p,Map<String,Object> now){
        if(!permitted()||!id.equals(child)||!p.equals(parent))return;
        android.content.SharedPreferences prefs=getSharedPreferences("app_change_baseline",0);String key="v18_"+id+"_"+p;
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
    boolean localPermitted(){if(permitted())return true;SharedPreferences p=getSharedPreferences("family_control",0);return !online&&enabled()&&policy!=null&&parent.equals(p.getString("parent",""))&&parent.equals(p.getString("offline_parent",""))&&ControlReliability.offlineAllowed(true,linked,ready,verifiedOnline,SystemClock.elapsedRealtime(),disconnectedAt);}
    void enforce(String pkg){
        if(!localPermitted()||!apps.containsKey(pkg))return;
        if(Boolean.FALSE.equals(policy.child("familyEnabled").getValue(Boolean.class))||!screenAvailable())return;
        DataSnapshot a=policy.child("apps").child(pkg.replace('.','~'));
        Long limit=number(a.child("limit")),total=number(policy.child("total"));
        boolean overall=(dailyReached()||(Boolean.TRUE.equals(policy.child("paused").getValue(Boolean.class))&&!extraActive()))&&!alwaysAllowed(pkg);
        boolean block=Boolean.TRUE.equals(a.child("blocked").getValue(Boolean.class))||(limit!=null&&limit>=0&&usage.containsKey(pkg)&&usage.get(pkg)>=limit*60000L)||overall;
        Long first=firstInstalled.get(pkg),since=number(policy.child("reviewSince")),approved=number(policy.child("approvedInstalls").child(pkg.replace('.','~')));if(first!=null&&since!=null&&first>=since&&!first.equals(approved))block=true;
        boolean bedtime=bedtimeActive();if(bedtime)block=true;
        long now=SystemClock.elapsedRealtime();if(block&&now-lastHome>2000){lastHome=now;performGlobalAction(GLOBAL_ACTION_HOME);android.widget.Toast.makeText(this,bedtime?"Bedtime • apps unavailable until morning":overall?"Apps blocked by family policy":"App restriction active",android.widget.Toast.LENGTH_SHORT).show();if(overall&&!bedtime){try{Intent screen=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(screen);}catch(Exception ignored){}}}
    }
    int bedtimeMinute(String key,int fallback){Long n=policy==null?null:number(policy.child(key));return n==null?fallback:n.intValue();}
    boolean bedtimeActive(){return localPermitted()&&!Boolean.FALSE.equals(policy.child("familyEnabled").getValue(Boolean.class))&&Boolean.TRUE.equals(policy.child("bedtimeEnabled").getValue(Boolean.class))&&BedtimeSchedule.active(bedtimeMinute("bedtimeStart",1260),bedtimeMinute("bedtimeEnd",420),BedtimeSchedule.minute(Calendar.getInstance()));}
    void applyBedtimeLock(){
        if(!bedtimeActive())return;
        String window=BedtimeSchedule.window(Calendar.getInstance(),bedtimeMinute("bedtimeStart",1260),bedtimeMinute("bedtimeEnd",420));
        if(window.isEmpty())return;
        SharedPreferences prefs=getSharedPreferences("family_control",0);String key="bedtime_lock_"+parent;
        if(window.equals(prefs.getString(key,"")))return;
        // Do not interrupt calls, emergency tools or protected settings. If already locked, no additional lock is needed.
        KeyguardManager kg=getSystemService(KeyguardManager.class);
        PowerManager pm=getSystemService(PowerManager.class);
        if((kg!=null&&kg.isKeyguardLocked())||(pm!=null&&!pm.isInteractive())){prefs.edit().putString(key,window).apply();return;}
        if(!screenAvailable()||!apps.containsKey(foreground))return;
        // One lock attempt per bedtime window; subsequent attempts to open eligible apps are handled by normal app policy.
        prefs.edit().putString(key,window).apply();
        boolean accepted=Build.VERSION.SDK_INT>=28&&performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        if(!accepted)performGlobalAction(GLOBAL_ACTION_HOME);
    }
    boolean screenAvailable(){PowerManager pm=getSystemService(PowerManager.class);KeyguardManager kg=getSystemService(KeyguardManager.class);return pm!=null&&pm.isInteractive()&&kg!=null&&!kg.isKeyguardLocked();}
    int category(String pkg){String key=pkg.replace('.','~');return policy==null?FamilyCategories.ENTERTAINMENT:FamilyCategories.category(Boolean.TRUE.equals(policy.child("apps").child(key).child("blocked").getValue(Boolean.class)),Boolean.TRUE.equals(policy.child("alwaysAllow").child(key).getValue(Boolean.class)));}
    boolean alwaysAllowed(String pkg){return policy!=null&&category(pkg)==FamilyCategories.AVAILABLE;}
    long entertainmentMs(){long used=0;for(Map.Entry<String,Long> entry:usage.entrySet())if(category(entry.getKey())==FamilyCategories.ENTERTAINMENT)used+=Math.max(0L,entry.getValue());return used;}
    boolean extraActive(){if(policy==null)return false;Long at=number(policy.child("extraTime").child("at")),mins=number(policy.child("extraTime").child("minutes"));long now=System.currentTimeMillis();return at!=null&&mins!=null&&mins>0&&mins<=30&&now>=at-10000L&&now<at+mins*60000L;}
    boolean dailyReached(){return policy!=null&&FamilyCategories.reached(!Boolean.FALSE.equals(policy.child("blockAtLimit").getValue(Boolean.class)),number(policy.child("total")),entertainmentMs(),!usage.isEmpty(),extraActive());}
    void clearLimitDisplay(){getSharedPreferences("family_limit_display",0).edit().clear().apply();}
    void updateLimitState(){
        if(!localPermitted()||Boolean.FALSE.equals(policy.child("familyEnabled").getValue(Boolean.class))){clearLimitDisplay();limitWasReached=false;return;}
        boolean reached=dailyReached(),paused=Boolean.TRUE.equals(policy.child("paused").getValue(Boolean.class))&&!extraActive(),bedtime=bedtimeActive();
        if(!reached&&!paused&&!bedtime){clearLimitDisplay();limitWasReached=false;return;}
        Set<String> allowed=new HashSet<>();for(String pkg:apps.keySet())if(!bedtime&&alwaysAllowed(pkg)&&!Boolean.TRUE.equals(policy.child("apps").child(pkg.replace('.','~')).child("blocked").getValue(Boolean.class)))allowed.add(pkg);
        Long total=number(policy.child("total"));getSharedPreferences("family_limit_display",0).edit().putString("parent",parent).putBoolean("limited",true).putBoolean("paused",paused&&!reached).putBoolean("bedtime",bedtime).putInt("bedtimeEnd",bedtimeMinute("bedtimeEnd",420)).putLong("limit",total==null?-1:total).putLong("used",entertainmentMs()/60000L).putLong("updated",System.currentTimeMillis()).putStringSet("allowed",allowed).apply();
        if(reached&&!bedtime&&!limitWasReached&&screenAvailable()&&apps.containsKey(foreground)&&!alwaysAllowed(foreground)){
            String day=new java.text.SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());SharedPreferences p=getSharedPreferences("family_control",0);String key="daily_lock_"+parent;
            if(!day.equals(p.getString(key,""))){p.edit().putString(key,day).apply();if(Build.VERSION.SDK_INT>=28)performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);else performGlobalAction(GLOBAL_ACTION_HOME);}
            limitWasReached=true;
        }
    }
    void clearLive(){if(livePublished&&!child.isEmpty()&&!parent.isEmpty())FirebaseDatabase.getInstance().getReference("liveUsage").child(child).child(parent).removeValue();livePublished=false;livePending=false;}
    void reportLive(boolean measured){
        boolean consent=parent.equals(getSharedPreferences("family_control",0).getString("live_usage_parent",""));
        if(!consent||!measured||!permitted()){clearLive();sessionApp="";sessionStart=0;return;}if(livePending)return;
        String pkg=screenAvailable()&&apps.containsKey(foreground)?foreground:"";long now=SystemClock.elapsedRealtime();
        if(!pkg.equals(sessionApp)){sessionApp=pkg;sessionStart=now;}
        Map<String,Object> data=new HashMap<>();data.put("seconds",Math.min(86400L,Math.max(0,totalMs/1000L)));data.put("updatedAt",ServerValue.TIMESTAMP);
        if(!pkg.isEmpty()){data.put("appName",apps.get(pkg));data.put("sessionSeconds",Math.min(86400L,Math.max(0,(now-sessionStart)/1000L)));}
        final String id=child,p=parent;livePending=true;livePublished=true;
        FirebaseDatabase.getInstance().getReference("liveUsage").child(id).child(p).setValue(data).addOnCompleteListener(t->{if(id.equals(child)&&p.equals(parent)){livePending=false;if(!parent.equals(getSharedPreferences("family_control",0).getString("live_usage_parent","")))clearLive();}});
    }
    void applyDevice(){
        if(!permitted())return;
        Long b=number(policy.child("brightness")),v=number(policy.child("volume")),l=number(policy.child("lockAt")),home=number(policy.child("homeAt"));
        if(home!=null&&ControlReliability.fresh(System.currentTimeMillis(),home,60000L)){SharedPreferences prefs=getSharedPreferences("family_control",0);String key="home_"+parent;if(home>prefs.getLong(key,0)){String result="No eligible foreground app";if(screenAvailable()&&apps.containsKey(foreground)){boolean ok=performGlobalAction(GLOBAL_ACTION_HOME);result=ok?"Android accepted Home action":"Android rejected Home action";if(ok){foreground="";sessionApp="";sessionStart=0;}}prefs.edit().putLong(key,home).putString(key+"_result",result).apply();lastHealth=0;}}
        try{if(b!=null&&b>=10&&b<=100&&Settings.System.canWrite(this)&&!Integer.valueOf(b.intValue()).equals(lastBrightness)){Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);if(Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,Math.max(26,(int)(b*255/100))))lastBrightness=b.intValue();}}catch(Exception ignored){}
        try{if(v!=null&&v>=0&&v<=100&&!Integer.valueOf(v.intValue()).equals(lastVolume)){AudioManager a=getSystemService(AudioManager.class);a.setStreamVolume(AudioManager.STREAM_MUSIC,(int)(v*a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)/100),0);lastVolume=v.intValue();}}catch(Exception ignored){}
        if(l!=null&&ControlReliability.fresh(System.currentTimeMillis(),l,60000L)){
            String k="lock_"+parent;SharedPreferences p=getSharedPreferences("family_control",0);if(l>p.getLong(k,0)){boolean ok=Build.VERSION.SDK_INT>=28&&performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);p.edit().putLong(k,l).putString(k+"_result",ok?"Android accepted lock action":"Lock unavailable or rejected").apply();lastHealth=0;}
        }
    }
    void sendHealth(boolean measured){
        if(healthPending||!permitted())return;lastHealth=SystemClock.elapsedRealtime();healthPending=true;
        String id=child,p=parent;SharedPreferences prefs=getSharedPreferences("family_control",0);
        Map<String,Object> h=new HashMap<>();h.put("updatedAt",ServerValue.TIMESTAMP);h.put("usageReady",measured);h.put("policyEnabled",!Boolean.FALSE.equals(policy.child("familyEnabled").getValue(Boolean.class)));h.put("blockRequested",Boolean.TRUE.equals(policy.child("paused").getValue(Boolean.class)));
        for(String name:new String[]{"lock","home"}){String key=name+"_"+p;long at=prefs.getLong(key,0);if(at>0){h.put(name+"At",at);h.put(name+"Result",prefs.getString(key+"_result","No acknowledgement"));}}
        FirebaseDatabase.getInstance().getReference("controlHealth").child(id).child(p).setValue(h).addOnCompleteListener(t->{healthPending=false;if(!t.isSuccessful())android.util.Log.w("JAPZControls","Heartbeat rejected",t.getException());});
    }
    void diagnostic(String state){getSharedPreferences("control_diagnostic",0).edit().putString("state",state).putInt("diagnosticVersion",BuildConfig.VERSION_CODE).putBoolean("bound",alive).putLong("heartbeat",System.currentTimeMillis()).putBoolean("online",online).putBoolean("linked",linked).putBoolean("ready",ready).apply();}
    void report(boolean measured){
        if(reportPending||!permitted())return;reportPending=true;Map<String,Object> root=new HashMap<>(),items=new HashMap<>();
        for(String pkg:apps.keySet()){Map<String,Object> app=new HashMap<>();app.put("name",apps.get(pkg));app.put("minutes",Math.min(1440L,usage.getOrDefault(pkg,0L)/60000L));items.put(pkg.replace('.','~'),app);}
        root.put("apps",items);root.put("usageMeasured",measured);root.put("updatedAt",ServerValue.TIMESTAMP);root.put("state",Boolean.TRUE.equals(policy.child("paused").getValue(Boolean.class))&&!extraActive()&&!Boolean.FALSE.equals(policy.child("familyEnabled").getValue(Boolean.class))?"Control service active; manual block policy loaded":measured?"Control service active; app usage available":"Usage access missing; app time limits inactive");
        Map<String,Object> changes=new HashMap<>();changes.put("controlReports/"+child+"/"+parent,root);
        if(measured){Map<String,Object> m=new HashMap<>();m.put("minutes",Math.min(1440L,totalMs/60000L));m.put("updatedAt",ServerValue.TIMESTAMP);changes.put("status/"+child,m);}
        FirebaseDatabase.getInstance().getReference().updateChildren(changes).addOnCompleteListener(t->{reportPending=false;getSharedPreferences("control_diagnostic",0).edit().putString("report",t.isSuccessful()?"Cloud report accepted":"Cloud report rejected — check published Firebase rules").putLong("reportAt",System.currentTimeMillis()).apply();if(!t.isSuccessful())android.util.Log.w("JAPZControls","Control report failed",t.getException());});
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){
        if(!alive||event==null||event.getPackageName()==null)return;
        try{if(event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){String next=event.getPackageName().toString();if(!next.equals(foreground)){foreground=next;sessionApp="";sessionStart=0;}enforce(foreground);}}
        catch(Exception e){recordFailure("Accessibility event",e);}
    }
    @Override public void onInterrupt(){foreground="";sessionApp="";sessionStart=0;lifecycle("Android interrupted accessibility feedback",alive);diagnostic("Accessibility interrupted");}
    void stopBinding(String reason){
        alive=false;handler.removeCallbacksAndMessages(null);
        lifecycle(reason,false);diagnostic("Service not bound");
        try{if(connectionRef!=null&&connectionListener!=null)connectionRef.removeEventListener(connectionListener);}catch(Exception e){recordFailure("Connection cleanup",e);}
        connectionRef=null;connectionListener=null;online=false;verifiedOnline=false;disconnectedAt=0;
        try{detach();}catch(Exception e){recordFailure("Policy cleanup",e);}
        try{getSystemService(NotificationManager.class).cancel(702);}catch(Exception e){recordFailure("Notification cleanup",e);}
        getSharedPreferences("control_diagnostic",0).edit().putBoolean("bound",false).putBoolean("online",false).putBoolean("ready",false).putBoolean("linked",false).apply();
    }
    @Override public boolean onUnbind(Intent intent){stopBinding("Android unbound the service");return super.onUnbind(intent);}
    @Override public void onDestroy(){stopBinding("Service destroyed by Android");super.onDestroy();}

}
