package com.japz.family360;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(dark);
        getWindow().setNavigationBarColor(dark);
        auth=FirebaseAuth.getInstance();
        db=FirebaseDatabase.getInstance().getReference();
        render();
    }
    int dp(int n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    void shell(String subtitle){
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(dark);
        body=new LinearLayout(this); body.setOrientation(1);
        body.setPadding(dp(24),dp(48),dp(24),dp(36));
        scroll.addView(body); setContentView(scroll);
        label("J A P Z   /   F A M I L Y",12,gold);
        TextView h=label(BuildConfig.IS_PARENT?"Family 360":"Kids 360",34,white);h.setTypeface(null,Typeface.BOLD);
        label(subtitle,16,white);
        status=label("",14,gold);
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
        busy=false; FirebaseUser u=auth.getCurrentUser();
        if(BuildConfig.IS_PARENT){if(u==null||u.isAnonymous())login();else if(!u.isEmailVerified())verify(u);else parent(u);}
        else {if(u==null)childStart();else if(u.isAnonymous())child(u);else {auth.signOut();childStart();}}
    }
    void login(){
        shell("Parent sign in • V1 preview");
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
    void parent(FirebaseUser u){
        shell("Parent dashboard • Family connection");
        label("Your parent ID",14,gold);label(u.getUid(),14,white);
        button("Copy parent ID",()->copy("Parent ID",u.getUid()));
        label("Enter the child ID after the child has explicitly linked your parent ID.",14,white);
        EditText child=field("Child ID",false);
        child.setText(getPreferences(0).getString("child_"+u.getUid(),""));
        TextView report=label("No report loaded",24,white);
        EditText goal=field("Daily goal in minutes",false);goal.setInputType(InputType.TYPE_CLASS_NUMBER);
        button("Refresh shared screen time",()->{String id=val(child);if(!uidOk(id)){msg("Enter a valid child ID.");return;}
            report.setText("Loading…");db.child("status").child(id).get().addOnSuccessListener(s->{getPreferences(0).edit().putString("child_"+u.getUid(),id).apply();Long m=s.child("minutes").getValue(Long.class);Long ts=s.child("updatedAt").getValue(Long.class);report.setText(m==null?"No shared report":m+" min • last shared "+(ts==null?"":new java.util.Date(ts).toString()));msg("Report refreshed.");}).addOnFailureListener(e->{report.setText("Report not available");error(e);});});
        button("Set daily goal (not enforced)",()->{String id=val(child);int m;try{m=Integer.parseInt(val(goal));}catch(Exception e){msg("Enter a number from 0 to 1440.");return;}if(!uidOk(id)||m<0||m>1440){msg("Check child ID and minutes.");return;}db.child("goals").child(id).setValue(m).addOnSuccessListener(x->msg("Goal saved. Child can refresh it.")).addOnFailureListener(this::error);});
        label("Preview only: no remote lock, tracking or app blocking.",13,white);
        button("Sign out",()->{auth.signOut();render();});
    }
    void childStart(){
        shell("Your device, your family.");
        label("This visible app can share your total daily screen-time minutes with a parent you choose. It does not collect messages, location or app names for sharing. You can unlink at any time. Ask your parent to set up the app with you.",16,white);
        button("Continue and create device account",()->{busy=true;auth.signInAnonymously().addOnSuccessListener(x->render()).addOnFailureListener(this::error);});
    }
    void child(FirebaseUser u){
        shell("Child dashboard • V1 preview");
        String id=u.getUid();label("Your child ID",14,gold);label(id,14,white);
        button("Copy child ID",()->copy("Child ID",id));
        TextView linked=label("Checking family connection…",15,white);
        EditText parent=field("Parent ID",false);
        db.child("links").child(id).get().addOnSuccessListener(s->linked.setText(s.exists()?"Linked to parent: "+s.getValue(String.class):"Not linked")).addOnFailureListener(this::error);
        button("Link this parent",()->{String p=val(parent);if(!uidOk(p)||p.equals(id)){msg("Enter a valid parent ID.");return;}
            new AlertDialog.Builder(this).setTitle("Share with this parent?").setMessage("Confirm this ID belongs to your parent. They may see minutes you choose to share and set a daily goal. Re-linking replaces the previous parent.").setNegativeButton("Cancel",null).setPositiveButton("Link",(d,w)->{
                Map<String,Object> updates=new HashMap<>();updates.put("links/"+id,p);updates.put("status/"+id,null);updates.put("goals/"+id,null);
                db.updateChildren(updates).addOnSuccessListener(x->render()).addOnFailureListener(this::error);
            }).show();});
        button("Open Android Usage Access",()->startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        TextView local=label("Today's screen time: not measured",20,white);
        button("Measure today's minutes",()->{Integer m=minutes();if(m!=null)local.setText("Today's screen time: "+m+" min (estimate)");});
        button("Share today's minutes",()->{Integer m=minutes();if(m==null)return;
            db.child("links").child(id).get().addOnSuccessListener(s->{if(!s.exists()){msg("Link a parent first.");return;}new AlertDialog.Builder(this).setTitle("Share "+m+" minutes?").setMessage("Only the total minutes and report time are shared with your linked parent.").setNegativeButton("Cancel",null).setPositiveButton("Share",(d,w)->{Map<String,Object> v=new HashMap<>();v.put("minutes",m);v.put("updatedAt",ServerValue.TIMESTAMP);db.child("status").child(id).setValue(v).addOnSuccessListener(x->msg("Shared successfully.")).addOnFailureListener(this::error);}).show();}).addOnFailureListener(this::error);});
        button("Refresh daily goal",()->db.child("goals").child(id).get().addOnSuccessListener(s->msg(s.exists()?"Daily goal: "+s.getValue(Long.class)+" minutes (not enforced)":"No daily goal")).addOnFailureListener(this::error));
        button("Unlink and erase shared report",()->new AlertDialog.Builder(this).setTitle("Unlink parent?").setMessage("The parent will lose access to your shared report.").setNegativeButton("Cancel",null).setPositiveButton("Unlink",(d,w)->{Map<String,Object> updates=new HashMap<>();updates.put("links/"+id,null);updates.put("status/"+id,null);updates.put("goals/"+id,null);db.updateChildren(updates).addOnSuccessListener(x->render()).addOnFailureListener(this::error);}).show());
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
