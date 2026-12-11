package com.japz.family360;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.BatteryManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import com.google.firebase.auth.*;
import com.google.firebase.database.*;
import java.util.*;

public class MainActivity extends Activity {
    private final int gold=0xffe4bd65, white=0xfffaf7ef, dark=0xff111111;
    private LinearLayout body;
    private FirebaseAuth auth;
    private DatabaseReference db;
    private TextView status;
    private boolean busy=false;
    private boolean updateChecking=false;
    private AlertDialog updateDialog;
    private long lastUpdateCheck=0;
    void checkForUpdate(boolean manual){
        if(updateChecking || !active || isFinishing())return;
        long elapsed=android.os.SystemClock.elapsedRealtime();
        if(!manual && lastUpdateCheck!=0 && elapsed-lastUpdateCheck<60000)return;
        lastUpdateCheck=elapsed;updateChecking=true;
        db.child("appUpdates").get().addOnCompleteListener(task->{
            updateChecking=false;
            if(!active||isFinishing()||isDestroyed())return;
            if(!task.isSuccessful()){if(manual)msg("Update check unavailable. Try again later.");return;}
            DataSnapshot data=task.getResult();
            Long version;
            String name,runId,notes;
            try{
                version=data.child("versionCode").getValue(Long.class);
                name=data.child("versionName").getValue(String.class);
                runId=data.child("runId").getValue(String.class);
                notes=data.child("notes").getValue(String.class);
            }catch(Exception e){if(manual)msg("Update information is invalid.");return;}
            if(version==null||version<=BuildConfig.VERSION_CODE){if(manual)msg("You have the latest published version, or no update has been published.");return;}
            if(runId==null||!runId.matches("[0-9]{1,20}")||name==null||name.length()>60){if(manual)msg("Update information is invalid.");return;}
            if(updateDialog!=null&&updateDialog.isShowing())return;
            android.content.SharedPreferences prefs=getSharedPreferences("update_notice",MODE_PRIVATE);
            long now=System.currentTimeMillis();
            long previous=prefs.getLong("shownAt",0);
            if(!manual&&prefs.getLong("shownVersion",0)==version&&now>=previous&&now-previous<86400000L)return;
            String url="https://github.com/japsharis/JAPZ-Family-360/actions/runs/"+runId;
            String description="Installed: "+BuildConfig.VERSION_NAME+"\nAvailable: "+name+"\n\n"+(notes==null?"A new version is ready to download.":notes.substring(0,Math.min(notes.length(),500)))+"\n\nUpdate Now opens the official GitHub build. Sign in, download the ZIP, extract your APK and install it.";
            updateDialog=new AlertDialog.Builder(this).setTitle("New update available").setMessage(description)
                .setPositiveButton("Update Now",(d,which)->{try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}catch(Exception e){msg("Could not open GitHub. Try checking again.");}})
                .setNegativeButton("Later",(d,which)->{}).create();
            updateDialog.setOnDismissListener(d->updateDialog=null);
            updateDialog.show();
            prefs.edit().putLong("shownVersion",version).putLong("shownAt",now).apply();
        });
    }
    private boolean active=false, autoShare=false, sharePending=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayList<DatabaseReference> watchedRefs=new ArrayList<>();
    private final ArrayList<ValueEventListener> watchedListeners=new ArrayList<>();
    private final Runnable tick=new Runnable(){public void run(){if(active && autoShare && !BuildConfig.IS_PARENT){FirebaseUser u=auth.getCurrentUser();if(u!=null&&u.isAnonymous())shareNow(u.getUid(),false);handler.postDelayed(this,60000);}}};
    void clearWatch(){for(int i=0;i<watchedRefs.size();i++)watchedRefs.get(i).removeEventListener(watchedListeners.get(i));watchedRefs.clear();watchedListeners.clear();}
    void watch(DatabaseReference ref,java.util.function.Consumer<DataSnapshot> data,Runnable denied){
        ValueEventListener l=new ValueEventListener(){public void onDataChange(DataSnapshot s){if(active&&watchedListeners.contains(this))data.accept(s);}public void onCancelled(DatabaseError e){if(active&&watchedListeners.contains(this))denied.run();}};
        watchedRefs.add(ref);watchedListeners.add(l);ref.addValueEventListener(l);
    }
    @Override protected void onStart(){super.onStart();active=true;render();checkForUpdate(false);}
    @Override protected void onStop(){active=false;if(updateDialog!=null)updateDialog.dismiss();autoShare=false;handler.removeCallbacks(tick);clearWatch();super.onStop();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);clearWatch();super.onDestroy();}

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(dark);
        getWindow().setNavigationBarColor(dark);
        auth=FirebaseAuth.getInstance();
        db=FirebaseDatabase.getInstance().getReference();
    }
    int dp(int n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    void shell(String subtitle){
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(dark);
        body=new LinearLayout(this); body.setOrientation(1);
        body.setPadding(dp(20),dp(48),dp(20),dp(36));
        scroll.addView(body); setContentView(scroll);
        label("J A P Z   /   F A M I L Y   •   "+BuildConfig.VERSION_NAME,12,gold);
        TextView h=label(BuildConfig.IS_PARENT?"Family 360":"Kids 360",34,white);h.setTypeface(null,Typeface.BOLD);
        label(subtitle,16,white);
        status=label("",14,gold);
        TextView updates=label("Check for updates",13,gold);updates.setContentDescription("Check for application updates");updates.setOnClickListener(v->checkForUpdate(true));
    }
    TextView label(String s,int size,int color){
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size);t.setTextColor(color);
        t.setPadding(0,dp(9),0,dp(9));body.addView(t);return t;
    }
    EditText field(String hint,boolean pass){
        EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextColor(white);e.setHintTextColor(0xffaaaaaa);
        e.setInputType(pass?129:1);e.setPadding(dp(14),dp(12),dp(14),dp(12));
        GradientDrawable d=new GradientDrawable();d.setColor(0xff242424);d.setCornerRadius(dp(12));e.setBackground(d);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(8),0,dp(8));body.addView(e,p);return e;
    }
    void button(String s,Runnable r){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(dark);
        GradientDrawable d=new GradientDrawable();d.setColor(gold);d.setCornerRadius(dp(16));b.setBackground(d);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(50));p.setMargins(0,dp(6),0,dp(6));body.addView(b,p);
        b.setOnClickListener(v->{if(!busy)r.run();});
    }
    void msg(String s){status.setText(s);}
    void error(Exception e){busy=false;msg("Could not complete. Check connection, permissions and configuration.");}
    String val(EditText e){return e.getText().toString().trim();}
    boolean uidOk(String s){return s.matches("[A-Za-z0-9_-]{20,128}");}
    void copy(String title,String value){((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(title,value));msg("Copied. Share only with your family member.");}
    void render(){
        clearWatch(); autoShare=false; handler.removeCallbacks(tick); busy=false; FirebaseUser u=auth.getCurrentUser();
        if(BuildConfig.IS_PARENT){if(u==null||u.isAnonymous())login();else if(!u.isEmailVerified())verify(u);else parent(u);}
        else {if(u==null)childStart();else if(u.isAnonymous())child(u);else {auth.signOut();childStart();}}
    }
    void login(){
        shell("Parent sign in • V3 preview");
        EditText email=field("Email address",false);email.setInputType(33);
        EditText password=field("Password",true);
        button("Sign in",()->{if(val(email).isEmpty()||password.length()==0){msg("Enter email and password.");return;}busy=true;auth.signInWithEmailAndPassword(val(email),password.getText().toString()).addOnSuccessListener(x->render()).addOnFailureListener(this::error);});
        button("Create parent account",()->{if(val(email).isEmpty()||password.length()<8){msg("Enter email and at least 8 password characters.");return;}busy=true;auth.createUserWithEmailAndPassword(val(email),password.getText().toString()).addOnSuccessListener(x->{render();FirebaseUser created=auth.getCurrentUser();if(created!=null)created.sendEmailVerification().addOnSuccessListener(v->msg("Verification email sent.")).addOnFailureListener(this::error);}).addOnFailureListener(this::error);});
        button("Forgot password",()->{if(val(email).isEmpty()){msg("Enter your email.");return;}auth.sendPasswordResetEmail(val(email)).addOnSuccessListener(x->msg("Reset request sent. Check your inbox.")).addOnFailureListener(this::error);});
    }
    void verify(FirebaseUser u){
        shell("Verify your email address to protect your family.");
        button("Send verification email",()->u.sendEmailVerification().addOnSuccessListener(x->msg("Check your email inbox.")).addOnFailureListener(this::error));
        button("I have verified my email",()->{busy=true;u.reload().addOnSuccessListener(x->u.getIdToken(true).addOnSuccessListener(t->render()).addOnFailureListener(this::error)).addOnFailureListener(this::error);});
        button("Sign out",()->{auth.signOut();render();});
    }
    LinearLayout panel(){
        LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(18),dp(12),dp(18),dp(16));
        GradientDrawable d=new GradientDrawable();d.setColor(0xff212121);d.setCornerRadius(dp(22));d.setStroke(dp(1),0xff34302a);p.setBackground(d);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(10),0,dp(10));body.addView(p,lp);return p;
    }
    TextView cardText(LinearLayout p,String text,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextColor(color);t.setTextSize(size);t.setPadding(0,dp(5),0,dp(5));if(bold)t.setTypeface(null,Typeface.BOLD);p.addView(t);return t;
    }
    ProgressBar progress(LinearLayout p){
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(gold));bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff4a463d));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(14));lp.setMargins(0,dp(12),0,dp(8));p.addView(bar,lp);return bar;
    }
    String duration(long m){return m>=60?(m/60)+"h "+(m%60)+"m":m+" min";}
    boolean today(long ts){
        Calendar a=Calendar.getInstance(),b=Calendar.getInstance();b.setTimeInMillis(ts);
        return a.get(Calendar.YEAR)==b.get(Calendar.YEAR)&&a.get(Calendar.DAY_OF_YEAR)==b.get(Calendar.DAY_OF_YEAR);
    }
    void parent(FirebaseUser u){
        shell("Parent dashboard  •  Screen time");
        LinearLayout p=panel();
        cardText(p,"TODAY'S SCREEN TIME",12,gold,true);
        TextView report=cardText(p,"—",40,white,true);
        TextView stamp=cardText(p,"Connect a child to view reports",13,0xffbbbbbb,false);
        ProgressBar bar=progress(p);
        TextView summary=cardText(p,"Daily goal not set",15,white,false);
        final Long[] mins={null},target={null},timestamp={null};
        Runnable paint=()->{
            boolean fresh=timestamp[0]!=null&&today(timestamp[0]);
            report.setText(mins[0]==null?"—":duration(mins[0])+(fresh?"":" • earlier"));
            stamp.setText(timestamp[0]==null?"No shared report": "Last shared "+new java.text.SimpleDateFormat("dd MMM, HH:mm",Locale.getDefault()).format(new Date(timestamp[0]))+(fresh?"":" (not today)"));
            if(target[0]==null){summary.setText("Daily goal not set");bar.setProgress(0);}
            else if(mins[0]==null||!fresh){summary.setText("Goal: "+duration(target[0])+" • awaiting today's report");bar.setProgress(0);}
            else{long left=target[0]-mins[0];summary.setText("Goal: "+duration(target[0])+" • "+(left>0?duration(left)+" remaining":left==0?"Goal reached":duration(-left)+" over goal"));bar.setProgress(target[0]==0?100:(int)Math.min(100,mins[0]*100/target[0]));}
        };
        label("FAMILY CONNECTION",13,gold);
        EditText child=field("Linked child ID",false);
        child.setText(getPreferences(0).getString("child_"+u.getUid(),""));
        TextView conn=label("Not connected",14,white);
        final String[] selected={""};
        Runnable connect=()->{
            String id=val(child);if(!uidOk(id)){msg("Enter a valid child ID.");return;}
            clearWatch();selected[0]="";mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();conn.setText("Checking link…");
            final String parentId=u.getUid();
            watch(db.child("links").child(id),link->{
                if(!parentId.equals(link.getValue(String.class))){
                    selected[0]="";mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();conn.setText("Child is not linked to this account.");return;
                }
                if(id.equals(selected[0]))return;
                selected[0]=id;conn.setText("Linked • live report updates");
                getPreferences(0).edit().putString("child_"+parentId,id).apply();
                watch(db.child("status").child(id),data->{if(!id.equals(selected[0]))return;mins[0]=data.child("minutes").getValue(Long.class);timestamp[0]=data.child("updatedAt").getValue(Long.class);paint.run();},()->{mins[0]=null;timestamp[0]=null;paint.run();conn.setText("Report access unavailable");});
                watch(db.child("goals").child(id),data->{if(id.equals(selected[0])){target[0]=data.getValue(Long.class);paint.run();}},()->{target[0]=null;paint.run();});
            },()->{selected[0]="";mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();conn.setText("Link unavailable or removed");});
        };
        button("Connect / refresh child",connect);
        button("Show parent pairing ID",()->new AlertDialog.Builder(this).setTitle("Parent pairing ID").setMessage(u.getUid()+"\nShare privately with your child.").setPositiveButton("Copy",(d,w)->copy("Parent ID",u.getUid())).setNegativeButton("Close",null).show());
        label("SCREEN TIME GOAL",13,gold);
        EditText goal=field("Daily goal in minutes",false);goal.setInputType(InputType.TYPE_CLASS_NUMBER);
        button("Save daily goal",()->{String id=selected[0];int m;try{m=Integer.parseInt(val(goal));}catch(Exception e){msg("Enter a number from 0 to 1440.");return;}if(!uidOk(id)||m<0||m>1440){msg("Connect your child and check minutes.");return;}db.child("goals").child(id).setValue(m).addOnSuccessListener(x->msg("Goal saved and synced.")).addOnFailureListener(this::error);});
        label("Daily goals are reminders, not enforced restrictions. Reports are shared by the linked child; no remote lock or location tracking in this preview.",13,0xffbbbbbb);
        button("Sign out",()->{auth.signOut();render();});
        if(uidOk(val(child)))connect.run();
    }
    void childStart(){
        shell("Your device, your family.");
        label("This visible app can share your total daily screen-time minutes with a parent you choose. You can share manually or enable updates while this screen is open. App names remain on your device. You can stop sharing or unlink at any time.",16,white);
        button("Continue and create device account",()->{busy=true;auth.signInAnonymously().addOnSuccessListener(x->render()).addOnFailureListener(this::error);});
    }
    void child(FirebaseUser u){
        shell("Child dashboard  •  My wellbeing");
        String id=u.getUid();
        LinearLayout p=panel();cardText(p,"TODAY'S SCREEN TIME",12,gold,true);
        TextView local=cardText(p,"—",40,white,true);
        ProgressBar bar=progress(p);
        TextView goalView=cardText(p,"No daily goal",15,white,false);
        final Long[] target={null};final Integer[] measured={null};
        Runnable paint=()->{local.setText(measured[0]==null?"—":duration(measured[0]));if(target[0]==null){goalView.setText("No daily goal");bar.setProgress(0);}else if(measured[0]==null){goalView.setText("Daily goal: "+duration(target[0]));bar.setProgress(0);}else{long remaining=target[0]-measured[0];goalView.setText("Goal: "+duration(target[0])+" • "+(remaining>0?duration(remaining)+" remaining":"Time goal reached"));bar.setProgress(target[0]==0?100:(int)Math.min(100,measured[0]*100L/target[0]));}};
        watch(db.child("goals").child(id),s->{target[0]=s.getValue(Long.class);paint.run();},()->{target[0]=null;paint.run();});
        BatteryManager bm=(BatteryManager)getSystemService(BATTERY_SERVICE);int battery=bm==null?-1:bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        if(battery>=0&&battery<=100)cardText(p,"Device battery: "+battery+"% (local only)",13,0xffbbbbbb,false);
        button("Enable Android Usage Access",()->startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        button("Measure today's screen time",()->{measured[0]=minutes();paint.run();});
        button("View my app usage (local)",()->showApps());
        label("FAMILY CONNECTION",13,gold);
        button("Show child pairing ID",()->new AlertDialog.Builder(this).setTitle("Child pairing ID").setMessage(id+"\nShare privately with your parent.").setPositiveButton("Copy",(d,w)->copy("Child ID",id)).setNegativeButton("Close",null).show());
        TextView linked=label("Checking link…",15,white);
        EditText parent=field("Parent ID",false);
        Switch automatic=new Switch(this);automatic.setText("Auto share while this app is open");automatic.setTextColor(white);automatic.setPadding(0,dp(12),0,dp(12));body.addView(automatic);automatic.setEnabled(false);
        automatic.setOnCheckedChangeListener((v,on)->{
            handler.removeCallbacks(tick);autoShare=false;
            if(!on){msg("Automatic sharing stopped.");return;}
            new AlertDialog.Builder(this).setTitle("Enable visible automatic sharing?").setMessage("While this app is open, share only total screen-time minutes with your linked parent every minute. No app names or location are sent. Leaving this app stops sharing.").setNegativeButton("Cancel",(d,w)->automatic.setChecked(false)).setOnCancelListener(d->automatic.setChecked(false)).setPositiveButton("Enable",(d,w)->{if(active&&automatic.isChecked()){autoShare=true;handler.post(tick);msg("Automatic sharing is on while this app is open.");}}).show();
        });
        watch(db.child("links").child(id),s->{linked.setText(s.exists()?"Parent linked":"Not linked");automatic.setEnabled(s.exists());if(!s.exists())automatic.setChecked(false);},()->{linked.setText("Connection unavailable");automatic.setChecked(false);automatic.setEnabled(false);});
        button("Link parent",()->{String pId=val(parent);if(!uidOk(pId)||pId.equals(id)){msg("Enter a valid parent ID.");return;}new AlertDialog.Builder(this).setTitle("Link this parent?").setMessage("Confirm the ID belongs to your parent. Relinking removes the previous report and goal.").setNegativeButton("Cancel",null).setPositiveButton("Link",(d,w)->{automatic.setChecked(false);Map<String,Object> updates=new HashMap<>();updates.put("links/"+id,pId);updates.put("status/"+id,null);updates.put("goals/"+id,null);db.updateChildren(updates).addOnSuccessListener(x->render()).addOnFailureListener(this::error);}).show();});
        button("Share today's minutes once",()->{Integer m=minutes();if(m==null)return;measured[0]=m;paint.run();new AlertDialog.Builder(this).setTitle("Share "+m+" minutes?").setMessage("Only total minutes and report time go to your linked parent.").setNegativeButton("Cancel",null).setPositiveButton("Share",(d,w)->shareNow(id,true)).show();});
        button("Unlink and erase shared report",()->new AlertDialog.Builder(this).setTitle("Unlink parent?").setMessage("Stop sharing and remove the existing report and goal.").setNegativeButton("Cancel",null).setPositiveButton("Unlink",(d,w)->{automatic.setChecked(false);Map<String,Object> updates=new HashMap<>();updates.put("links/"+id,null);updates.put("status/"+id,null);updates.put("goals/"+id,null);db.updateChildren(updates).addOnSuccessListener(x->render()).addOnFailureListener(this::error);}).show());
        label("Daily goals do not block apps. Automatic sharing is off whenever you reopen this screen.",13,0xffbbbbbb);
    }
    void shareNow(String id,boolean manual){
        if(sharePending||!active||(!manual&&!autoShare))return;
        Integer m=minutes();if(m==null){autoShare=false;handler.removeCallbacks(tick);return;}
        sharePending=true;
        db.child("links").child(id).get().addOnSuccessListener(s->{
            if(!active||(!manual&&!autoShare)||!s.exists()){sharePending=false;return;}
            Map<String,Object> report=new HashMap<>();report.put("minutes",m);report.put("updatedAt",ServerValue.TIMESTAMP);
            db.child("status").child(id).setValue(report).addOnCompleteListener(t->{sharePending=false;if(active)msg(t.isSuccessful()?"Last shared: "+duration(m):"Share failed. Check connection.");});
        }).addOnFailureListener(e->{sharePending=false;if(active)error(e);});
    }
    void showApps(){
        if(minutes()==null)return;
        Calendar c=Calendar.getInstance();c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
        UsageStatsManager mgr=(UsageStatsManager)getSystemService(USAGE_STATS_SERVICE);
        ArrayList<UsageStats> list=new ArrayList<>(mgr.queryAndAggregateUsageStats(c.getTimeInMillis(),System.currentTimeMillis()).values());
        list.sort((a,b)->Long.compare(b.getTotalTimeInForeground(),a.getTotalTimeInForeground()));
        StringBuilder report=new StringBuilder();int count=0;for(UsageStats item:list){long m=item.getTotalTimeInForeground()/60000;if(m<1||count>=20)break;String name=item.getPackageName();try{name=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(name,0)).toString();}catch(Exception ignored){}report.append(name).append("  •  ").append(duration(m)).append("\n\n");count++;}
        new AlertDialog.Builder(this).setTitle("Today's app usage • local only").setMessage(count==0?"No usage recorded yet.":report.toString()).setPositiveButton("Close",null).show();
    }
    Integer minutes(){
        AppOpsManager ops=(AppOpsManager)getSystemService(APP_OPS_SERVICE);
        if(ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())!=AppOpsManager.MODE_ALLOWED){msg("Enable Usage Access in Android settings first.");return null;}
        Calendar c=Calendar.getInstance();c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
        UsageStatsManager mgr=(UsageStatsManager)getSystemService(USAGE_STATS_SERVICE);
        long sum=0;Map<String,UsageStats> stats=mgr.queryAndAggregateUsageStats(c.getTimeInMillis(),System.currentTimeMillis());
        if(stats!=null)for(UsageStats s:stats.values())sum+=s.getTotalTimeInForeground();
        return (int)Math.min(1440,Math.max(0,sum/60000));
    }
}
