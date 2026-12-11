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
    private LinearLayout body, root;
    private int parentTab=0;
    private FirebaseAuth auth;
    private DatabaseReference db;
    private TextView status;
    private boolean busy=false;
    private String pendingCode="", childCode="", childCodeOwner="", childParent="";
    private long childCodeExpiry=0;
    private String waitingCode="";
    private DatabaseReference inviteRef;
    private ValueEventListener inviteListener;
    private String locationParent="";
    private boolean locationBusy=false;

    private UpdateController updater;
    void checkForUpdate(boolean manual){if(updater!=null)updater.check(manual);}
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
    @Override protected void onStop(){active=false;stopInviteWatch();if(updater!=null)updater.stop();autoShare=false;handler.removeCallbacks(tick);clearWatch();super.onStop();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);if(updater!=null)updater.stop();clearWatch();super.onDestroy();}

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(dark);
        getWindow().setNavigationBarColor(dark);
        auth=FirebaseAuth.getInstance();
        db=FirebaseDatabase.getInstance().getReference();
        readInvite(getIntent());
        updater=new UpdateController(this);
    }
    void readInvite(Intent intent){
        if(!BuildConfig.IS_PARENT||intent==null||intent.getData()==null)return;
        android.net.Uri uri=intent.getData();
        if("japzfamily".equals(uri.getScheme())&&"pair".equals(uri.getHost())){
            String code=uri.getQueryParameter("code");if(code!=null&&code.matches("[0-9]{6}"))pendingCode=code;
        }
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);readInvite(intent);if(active)render();}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==91&&updater!=null)updater.resumeInstall();}
    boolean updateScreenActive(){return active&&!isFinishing()&&!isDestroyed();}
    int dp(int n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    void shell(String subtitle){
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(dark);
        body=new LinearLayout(this); body.setOrientation(1);
        body.setPadding(dp(20),dp(48),dp(20),dp(36));
        scroll.addView(body); root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(dark);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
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
        clearWatch(); stopInviteWatch(); autoShare=false; handler.removeCallbacks(tick); busy=false; FirebaseUser u=auth.getCurrentUser();
        if(BuildConfig.IS_PARENT){if(u==null||u.isAnonymous())login();else if(!u.isEmailVerified())verify(u);else parent(u);}
        else {if(u==null)childStart();else if(u.isAnonymous())child(u);else {auth.signOut();childStart();}}
    }
    void login(){
        shell("Parent sign in • V6 preview");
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
    class Ring extends View {
        android.graphics.Paint paint=new android.graphics.Paint(3);
        Long used=null,goal=null;boolean fresh=false;
        Ring(){super(MainActivity.this);setContentDescription("Screen time progress");}
        void update(Long m,Long g,boolean f){used=m;goal=g;fresh=f;setContentDescription((m==null?"No report":duration(m))+(g==null?", no daily goal":", goal "+duration(g)));invalidate();}
        @Override protected void onDraw(android.graphics.Canvas c){
            super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,rad=Math.min(x,y)-dp(19);
            if(rad<=0)return;
            paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(dp(11));paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setColor(0xff373737);c.drawCircle(x,y,rad,paint);
            if(used!=null&&goal!=null&&fresh){paint.setColor(gold);float ratio=goal==0?1f:Math.min(1f,used/(float)goal);c.drawArc(x-rad,y-rad,x+rad,y+rad,-90,360*ratio,false,paint);}
            paint.setStyle(android.graphics.Paint.Style.FILL);paint.setTextAlign(android.graphics.Paint.Align.CENTER);paint.setColor(white);paint.setTextSize(dp(31));c.drawText(used==null?"—":duration(used),x,y+dp(2),paint);
            paint.setColor(0xffb0b0b0);paint.setTextSize(dp(12));c.drawText(!fresh&&used!=null?"Earlier report":goal==null?"Daily goal not set":"of "+duration(goal)+" daily goal",x,y+dp(25),paint);
        }
    }
    class FeatureIcon extends View {
        final int kind;final android.graphics.Paint p=new android.graphics.Paint(3);
        FeatureIcon(int k){super(MainActivity.this);kind=k;}
        @Override protected void onDraw(android.graphics.Canvas c){
            super.onDraw(c);c.save();c.scale(getWidth()/32f,getHeight()/32f);p.setColor(gold);p.setStrokeWidth(2.2f);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            android.graphics.Path path=new android.graphics.Path();
            switch(kind){
                case 0:c.drawRoundRect(6,14,26,28,4,4,p);c.drawArc(10,3,22,20,180,180,false,p);c.drawCircle(16,20,2,p);break;
                case 1:c.drawCircle(16,12,9,p);c.drawCircle(16,12,3,p);path.moveTo(8,18);path.lineTo(16,29);path.lineTo(24,18);c.drawPath(path,p);break;
                case 2:for(int x=9;x<=23;x+=14)for(int y=9;y<=23;y+=14)c.drawCircle(x,y,4,p);break;
                case 3:path.moveTo(22,4);path.cubicTo(4,2,1,25,16,28);path.cubicTo(23,30,28,25,29,20);path.cubicTo(15,22,10,10,22,4);c.drawPath(path,p);break;
                case 4:path.moveTo(2,11);path.lineTo(16,4);path.lineTo(30,11);path.lineTo(16,18);path.close();c.drawPath(path,p);path.reset();path.moveTo(8,15);path.lineTo(8,23);path.quadTo(16,29,24,23);path.lineTo(24,15);c.drawPath(path,p);break;
                case 5:p.setStyle(android.graphics.Paint.Style.FILL);c.drawRoundRect(4,17,10,28,2,2,p);c.drawRoundRect(13,5,19,28,2,2,p);c.drawRoundRect(22,11,28,28,2,2,p);break;
                case 6:for(int y=7;y<=25;y+=9){c.drawLine(3,y,6,y+3,p);c.drawLine(6,y+3,10,y-3,p);c.drawLine(15,y,29,y,p);}break;
                case 7:c.drawRect(5,12,27,28,p);c.drawRect(3,8,29,14,p);c.drawLine(16,8,16,28,p);c.drawOval(6,1,16,8,p);c.drawOval(16,1,26,8,p);break;
            }c.restore();
        }
    }
    LinearLayout tile(String name,int kind,Runnable action){
        LinearLayout t=new LinearLayout(this);t.setOrientation(1);t.setPadding(dp(14),dp(12),dp(8),dp(10));t.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xff222222);bg.setCornerRadius(dp(16));t.setBackground(bg);
        t.addView(new FeatureIcon(kind),new LinearLayout.LayoutParams(dp(28),dp(28)));
        TextView title=cardText(t,name,15,white,true);title.setMaxLines(2);
        t.setContentDescription(name);t.setOnClickListener(v->action.run());t.setFocusable(true);return t;
    }
    void tiles(String[] names,Runnable[] actions){
        for(int i=0;i<names.length;i+=2){
            LinearLayout row=new LinearLayout(this);row.setOrientation(0);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(8);body.addView(row,rp);
            for(int j=i;j<Math.min(i+2,names.length);j++){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(86),1);if(j==i)lp.rightMargin=dp(8);row.addView(tile(names[j],j,actions[j]),lp);
            }
        }
    }
    Map<String,String> profiles(FirebaseUser u){
        Map<String,String> p=new LinkedHashMap<>();
        try{org.json.JSONObject j=new org.json.JSONObject(getPreferences(0).getString("profiles_"+u.getUid(),"{}"));Iterator<String> it=j.keys();while(it.hasNext()){String id=it.next();if(uidOk(id))p.put(id,j.getString(id));}}catch(Exception ignored){}
        String old=getPreferences(0).getString("child_"+u.getUid(),"");
        if(uidOk(old)&&!p.containsKey(old))p.put(old,"Child "+(p.size()+1));
        return p;
    }
    void saveProfiles(FirebaseUser u,Map<String,String> p){
        getPreferences(0).edit().putString("profiles_"+u.getUid(),new org.json.JSONObject(p).toString()).apply();
    }
    void rememberChild(FirebaseUser u,String id){
        Map<String,String> p=profiles(u);if(!p.containsKey(id)){p.put(id,"Child "+(p.size()+1));saveProfiles(u,p);}
        getPreferences(0).edit().putString("child_"+u.getUid(),id).apply();
    }
    void familyDialog(FirebaseUser u,java.util.function.Consumer<String> connect,Runnable pairing){
        Map<String,String> p=profiles(u);ArrayList<String> ids=new ArrayList<>(p.keySet());ArrayList<String> names=new ArrayList<>(p.values());names.add("＋ Add a child");
        new AlertDialog.Builder(this).setTitle("Family • choose child").setItems(names.toArray(new String[0]),(d,i)->{
            if(i>=ids.size()){pairing.run();return;}String id=ids.get(i);
            new AlertDialog.Builder(this).setTitle(p.get(id)).setItems(new String[]{"Switch to this child","Rename profile","Remove from this phone"},(q,k)->{
                if(k==0){connect.accept(id);}
                else if(k==1){EditText e=dialogField("Child display name",false);e.setText(p.get(id));e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});new AlertDialog.Builder(this).setTitle("Rename child").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(x,z)->{if(!val(e).isEmpty()){p.put(id,val(e));saveProfiles(u,p);render();}}).show();}
                else {p.remove(id);saveProfiles(u,p);if(id.equals(getPreferences(0).getString("child_"+u.getUid(),"")))getPreferences(0).edit().remove("child_"+u.getUid()).apply();render();}
            }).show();
        }).setNegativeButton("Close",null).show();
    }
    void nav(FirebaseUser u){
        LinearLayout row=new LinearLayout(this);row.setOrientation(0);row.setPadding(dp(5),dp(6),dp(5),dp(8));row.setBackgroundColor(0xff1b1b1b);root.addView(row,new LinearLayout.LayoutParams(-1,dp(68)));
        String[] labels={"Home","History","Tasks","Map","Others"};String[] symbols={"⌂","◷","✓","◎","⋯"};
        for(int i=0;i<labels.length;i++){final int index=i;LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);cell.setGravity(Gravity.CENTER);
            TextView icon=cardText(cell,symbols[i],22,i==parentTab?gold:0xff999999,true);icon.setGravity(Gravity.CENTER);icon.setPadding(0,0,0,0);
            TextView name=cardText(cell,labels[i],11,i==parentTab?gold:0xffaaaaaa,false);name.setGravity(Gravity.CENTER);name.setPadding(0,0,0,0);
            row.addView(cell,new LinearLayout.LayoutParams(0,-1,1));cell.setContentDescription(labels[i]);cell.setFocusable(true);cell.setOnClickListener(v->{parentTab=index;render();});
        }
    }
    void sectionCard(String title,String description,String action,Runnable run){
        LinearLayout p=panel();cardText(p,title,18,gold,true);cardText(p,description,14,white,false);
        TextView link=cardText(p,action+"  ›",14,gold,true);link.setOnClickListener(v->run.run());p.setOnClickListener(v->run.run());
    }
    void parent(FirebaseUser u){
        String[] titles={"Family dashboard","Usage history","Tasks & rewards","Family map","Settings"};
        shell(titles[parentTab]);body.setPadding(dp(16),dp(30),dp(16),dp(18));nav(u);
        final Long[] mins={null},target={null},timestamp={null};final String[] selected={""};
        TextView familyName=label("Choose child  ▾",19,gold);familyName.setTypeface(null,Typeface.BOLD);
        final Ring[] ring={null};final TextView[] stamp={null},summary={null},metric={null};
        Runnable paint=()->{
            boolean fresh=timestamp[0]!=null&&today(timestamp[0]);
            if(ring[0]!=null)ring[0].update(mins[0],target[0],fresh);
            if(stamp[0]!=null)stamp[0].setText(timestamp[0]==null?"No shared report":"Last shared "+new java.text.SimpleDateFormat("dd MMM, HH:mm",Locale.getDefault()).format(new Date(timestamp[0]))+(fresh?"":" • earlier"));
            if(summary[0]!=null){if(target[0]==null)summary[0].setText("Daily goal not set");else if(mins[0]==null||!fresh)summary[0].setText("Goal: "+duration(target[0])+" • awaiting report");else{long left=target[0]-mins[0];summary[0].setText(left>0?duration(left)+" remaining":left==0?"Goal reached":duration(-left)+" over goal");}}
            if(metric[0]!=null)metric[0].setText(mins[0]==null?"No shared report":duration(mins[0])+(fresh?" today":" • earlier"));
        };
        java.util.function.Consumer<String> connect=id->{
            if(!uidOk(id)){msg("Invalid child ID.");return;}
            clearWatch();selected[0]="";mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();msg("Checking family connection…");
            watch(db.child("links").child(id),link->{
                if(!u.getUid().equals(link.getValue(String.class))){selected[0]="";familyName.setText("Choose child  ▾");mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();msg("Child not linked.");return;}
                if(id.equals(selected[0]))return;
                selected[0]=id;rememberChild(u,id);familyName.setText(profiles(u).get(id)+"  ▾");msg("Child linked • shared reports");
                watch(db.child("status").child(id),data->{if(!id.equals(selected[0]))return;mins[0]=data.child("minutes").getValue(Long.class);timestamp[0]=data.child("updatedAt").getValue(Long.class);paint.run();},()->{if(id.equals(selected[0])){mins[0]=null;timestamp[0]=null;paint.run();}});
                watch(db.child("goals").child(id),data->{if(id.equals(selected[0])){target[0]=data.getValue(Long.class);paint.run();}},()->{if(id.equals(selected[0])){target[0]=null;paint.run();}});
            },()->{selected[0]="";familyName.setText("Choose child  ▾");mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();msg("Link unavailable or removed");});
        };
        Runnable pairing=()->parentPairDialog(u,connect);
        familyName.setOnClickListener(v->familyDialog(u,connect,pairing));
        if(parentTab==0){
            LinearLayout p=panel();cardText(p,"Today's screen time",15,0xffbbbbbb,false);ring[0]=new Ring();p.addView(ring[0],new LinearLayout.LayoutParams(-1,dp(190)));
            stamp[0]=cardText(p,"Connect a child to view reports",13,0xffbbbbbb,false);stamp[0].setGravity(Gravity.CENTER);
            summary[0]=cardText(p,"Daily goal not set",14,gold,false);summary[0].setGravity(Gravity.CENTER);
            sectionCard("Entertainment limit","Set a daily time goal and choose entertainment apps. Advisory only.","Edit goal and apps",()->new AlertDialog.Builder(this).setTitle("Entertainment settings").setItems(new String[]{"Daily total goal","Entertainment app list"},(d,i)->{if(i==0)goalDialog(selected[0],target[0]);else appCategories(u,selected[0],0);}).show());
            sectionCard("Always available","Choose apps agreed to remain available. Android access is not changed.","Manage apps",()->appCategories(u,selected[0],1));
            sectionCard("Always blocked","Agree which apps to avoid. No device-wide blocking yet.","Manage apps",()->appCategories(u,selected[0],2));
            String[] names={"Bedtime","School mode"};Runnable[] actions={()->planDialog(u,selected[0],"bedtime","Bedtime","Bedtime schedule (reminder only)"),()->planDialog(u,selected[0],"school","School mode","School schedule (reminder only)")};tiles(names,actions);
            button("＋ Connect child",pairing);
        }else if(parentTab==1){
            LinearLayout p=panel();cardText(p,"Latest screen-time report",14,gold,true);metric[0]=cardText(p,"No shared report",30,white,true);
            stamp[0]=cardText(p,"",13,0xffbbbbbb,false);
            button("Daily history • last 7 days",()->showHistory(u,selected[0]));
            button("Individual app usage",()->appCategories(u,selected[0],-1));
            label("Reports are shared explicitly by the child. Dates follow the child device's local day.",13,0xffaaaaaa);
        }else if(parentTab==2){
            sectionCard("Assigned task","Send one task or homework reminder and review the child's completion request.","Manage task",()->taskPanel(u,selected[0]));
            sectionCard("Rewards","Send a reward message or agreed extra time. No automatic access change.","Edit reward",()->planDialog(u,selected[0],"reward","Rewards","Reward or agreed bonus time"));
            sectionCard("Learning & activity","Create your own reading, maths, exercise or other activity task.","Assign activity",()->taskPanel(u,selected[0]));
        }else if(parentTab==3){
            sectionCard("Last shared location","View a location the child chose to share. No background tracking.","Open location",()->parentLocation(u,selected[0]));
            sectionCard("Home / safe-zone label","Save an agreed home or school name. Geofence alerts are not implemented.","Edit place name",()->planDialog(u,selected[0],"safezone","Home / school","Place name only, no automatic arrival alerts"));
        }else{
            button("Family management",()->familyDialog(u,connect,pairing));button("＋ Add child",pairing);
            button("Connect using existing child ID",()->{EditText e=dialogField("Existing child ID",false);new AlertDialog.Builder(this).setTitle("Existing connection").setView(e).setPositiveButton("Connect",(q,k)->connect.accept(val(e))).setNegativeButton("Cancel",null).show();});
            button("My account",()->new AlertDialog.Builder(this).setTitle("My account").setMessage("Verified email: "+u.getEmail()+"\nVersion: "+BuildConfig.VERSION_NAME).setPositiveButton("Close",null).show());
            button("Share app",()->{Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,"JAPZ Family 360: https://github.com/japsharis/JAPZ-Family-360/releases");startActivity(Intent.createChooser(i,"Share JAPZ Family 360"));});
            button("Check for updates",()->checkForUpdate(true));button("Sign out",()->{auth.signOut();render();});
        }
        String saved=getPreferences(0).getString("child_"+u.getUid(),"");if(uidOk(saved))connect.accept(saved);
        if(!pendingCode.isEmpty())pairing.run();else if(!waitingCode.isEmpty())watchParentInvite(u,waitingCode,connect);
    }
    String dayKey(){return new java.text.SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());}
    void showHistory(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        db.child("dailyHistory").child(id).child(u.getUid()).orderByKey().limitToLast(7).get().addOnSuccessListener(s->{
            if(!active)return;StringBuilder out=new StringBuilder();for(DataSnapshot day:s.getChildren()){Long m=day.child("minutes").getValue(Long.class);if(m!=null)out.append(day.getKey()).append("  •  ").append(duration(m)).append("\n");}
            new AlertDialog.Builder(this).setTitle("Daily screen-time history").setMessage(out.length()==0?"No history yet. The child can share today's report.":out.toString()).setPositiveButton("Close",null).show();
        }).addOnFailureListener(this::error);
    }
    void appCategories(FirebaseUser u,String id,int initial){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        DatabaseReference plan=db.child("familyPlans").child(id).child(u.getUid());
        db.child("sharedApps").child(id).child(u.getUid()).get().addOnSuccessListener(data->plan.get().addOnSuccessListener(config->{
            if(!active)return;ArrayList<String> apps=new ArrayList<>();HashMap<String,Long> usage=new HashMap<>();
            for(DataSnapshot item:data.child("apps").getChildren()){String n=item.child("name").getValue(String.class);Long min=item.child("minutes").getValue(Long.class);if(n!=null&&min!=null&&!usage.containsKey(n)){apps.add(n);usage.put(n,min);}}
            HashMap<String,Integer> cat=new HashMap<>();String[] fields={"entertainment","available","blocked"};String[] titles={"Entertainment","Always available","Always blocked"};
            for(int i=0;i<3;i++){String saved=config.child(fields[i]).getValue(String.class);if(saved!=null)for(String name:saved.split("\n"))if(!name.isEmpty()){cat.put(name,i);if(!apps.contains(name))apps.add(name);}}
            Collections.sort(apps,String.CASE_INSENSITIVE_ORDER);
            LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setPadding(dp(16),dp(5),dp(16),dp(8));
            EditText search=dialogField("Search apps",false);layout.addView(search);
            Spinner filter=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"All shared apps","Entertainment","Always available","Always blocked"});filter.setAdapter(adapter);layout.addView(filter);filter.setSelection(initial<0?0:initial+1);
            ListView list=new ListView(this);layout.addView(list,new LinearLayout.LayoutParams(-1,dp(300)));
            ArrayList<String> visible=new ArrayList<>();ArrayAdapter<String> rows=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>());list.setAdapter(rows);
            Runnable refresh=()->{visible.clear();rows.clear();String q=val(search).toLowerCase(Locale.ROOT);int f=filter.getSelectedItemPosition()-1;for(String name:apps){int c=cat.getOrDefault(name,-1);if((f<0||f==c)&&name.toLowerCase(Locale.ROOT).contains(q)){visible.add(name);rows.add(name+"   •   "+(usage.containsKey(name)?duration(usage.get(name)):"No usage shared")+"\n"+(c<0?"Unassigned":titles[c]));}}rows.notifyDataSetChanged();};
            search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int st,int c,int a){}public void onTextChanged(CharSequence t,int st,int before,int count){refresh.run();}public void afterTextChanged(android.text.Editable e){}});
            filter.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> p,View v,int i,long id2){refresh.run();}public void onNothingSelected(android.widget.AdapterView<?> p){}});
            list.setOnItemClickListener((par,v,pos,rowId)->{String name=visible.get(pos);new AlertDialog.Builder(this).setTitle(name).setItems(new String[]{"Entertainment","Always available","Always blocked (advisory)","Unassigned"},(d,k)->{if(k==3)cat.remove(name);else cat.put(name,k);refresh.run();}).show();});
            TextView explanation=new TextView(this);explanation.setText("Categories are family agreements only. Ask the child to share app usage if the list is empty.");explanation.setTextColor(0xffbbbbbb);layout.addView(explanation);refresh.run();
            new AlertDialog.Builder(this).setTitle("App categories & usage").setView(layout).setNegativeButton("Close",null).setPositiveButton("Save categories",(d,i)->{
                Map<String,Object> changes=new HashMap<>();for(int k=0;k<3;k++){ArrayList<String> group=new ArrayList<>();for(String app:apps)if(cat.getOrDefault(app,-1)==k)group.add(app);String v=android.text.TextUtils.join("\n",group);if(v.length()>3000){msg("Category too long. Select fewer apps.");return;}changes.put(fields[k],v.isEmpty()?null:v);}plan.updateChildren(changes).addOnSuccessListener(x->msg("App categories saved (advisory).")).addOnFailureListener(this::error);
            }).show();
        }).addOnFailureListener(this::error)).addOnFailureListener(this::error);
    }
    void taskPanel(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        DatabaseReference ref=db.child("taskFlow").child(id).child(u.getUid());
        ref.get().addOnSuccessListener(s->{if(!active)return;String text=s.child("title").getValue(String.class);Boolean done=s.child("done").getValue(Boolean.class),approved=s.child("approved").getValue(Boolean.class);
            String state=Boolean.TRUE.equals(approved)?"Approved":Boolean.TRUE.equals(done)?"Awaiting parent review":"Assigned";
            EditText e=dialogField("Task title",false);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(160)});if(text!=null)e.setText(text);
            AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Family task").setMessage(text==null?"Assign a new task":state).setView(e).setNegativeButton("Close",null).setPositiveButton("Assign / reset",(d,i)->{String v=val(e);if(v.isEmpty())return;Map<String,Object> m=new HashMap<>();m.put("title",v);m.put("done",false);m.put("approved",false);ref.setValue(m).addOnSuccessListener(x->msg("Task assigned.")).addOnFailureListener(this::error);});
            if(Boolean.TRUE.equals(done)&&!Boolean.TRUE.equals(approved))b.setNeutralButton("Approve",(d,i)->ref.child("approved").setValue(true).addOnSuccessListener(x->msg("Task approved.")).addOnFailureListener(this::error));
            b.show();
        }).addOnFailureListener(this::error);
    }
    void childTask(String id){
        if(!uidOk(childParent)){msg("Link a parent first.");return;}
        DatabaseReference ref=db.child("taskFlow").child(id).child(childParent);
        ref.get().addOnSuccessListener(s->{if(!active)return;String title=s.child("title").getValue(String.class);if(title==null){msg("No task assigned.");return;}
            boolean done=Boolean.TRUE.equals(s.child("done").getValue(Boolean.class));boolean approved=Boolean.TRUE.equals(s.child("approved").getValue(Boolean.class));
            AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("My task").setMessage(title+"\n\n"+(approved?"Approved":done?"Waiting for review":"Assigned")).setNegativeButton("Close",null);
            if(!done)b.setPositiveButton("Mark complete",(d,i)->ref.child("done").setValue(true).addOnSuccessListener(x->msg("Completion sent to parent.")).addOnFailureListener(this::error));b.show();
        }).addOnFailureListener(this::error);
    }
    void shareDetailedUsage(String id){
        if(!uidOk(childParent)){msg("Link a parent first.");return;}Integer total=minutes();if(total==null)return;String parent=childParent;
        new AlertDialog.Builder(this).setTitle("Share app usage?").setMessage("Send today's top 20 app names and time spent, and today's total, to your linked parent. No messages or current activity are shared. You can erase the report.").setNegativeButton("Cancel",null).setPositiveButton("Share",(d,i)->{
            if(!active||!parent.equals(childParent))return;
            Calendar c=Calendar.getInstance();c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
            UsageStatsManager mgr=(UsageStatsManager)getSystemService(USAGE_STATS_SERVICE);Map<String,UsageStats> raw=mgr.queryAndAggregateUsageStats(c.getTimeInMillis(),System.currentTimeMillis());if(raw==null){msg("Usage data unavailable.");return;}
            ArrayList<UsageStats> list=new ArrayList<>(raw.values());list.sort((x,y)->Long.compare(y.getTotalTimeInForeground(),x.getTotalTimeInForeground()));
            Map<String,Object> apps=new HashMap<>();int index=0;
            for(UsageStats item:list){long min=item.getTotalTimeInForeground()/60000;if(min<1||index>=20)break;String n=item.getPackageName();try{n=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(n,0)).toString();}catch(Exception ignored){}n=n.replace('\n',' ').replace('\r',' ');if(n.length()>100)n=n.substring(0,100);Map<String,Object> entry=new HashMap<>();entry.put("name",n);entry.put("minutes",Math.min(1440,min));apps.put(String.valueOf(index++),entry);}
            Map<String,Object> v=new HashMap<>();v.put("updatedAt",ServerValue.TIMESTAMP);v.put("apps",apps);Map<String,Object> daily=new HashMap<>();daily.put("minutes",total);daily.put("updatedAt",ServerValue.TIMESTAMP);
            Map<String,Object> changes=new HashMap<>();changes.put("sharedApps/"+id+"/"+parent,v);changes.put("dailyHistory/"+id+"/"+parent+"/"+dayKey(),daily);
            db.updateChildren(changes).addOnSuccessListener(x->msg("App usage and daily history shared.")).addOnFailureListener(this::error);
        }).show();
    }
    void clearExtras(Map<String,Object> changes,String id,String parent){
        if(uidOk(parent))for(String key:new String[]{"sharedApps","dailyHistory","taskFlow"})changes.put(key+"/"+id+"/"+parent,null);
    }
    EditText dialogField(String hint,boolean number){
        EditText e=new EditText(this);e.setHint(hint);e.setTextColor(white);e.setHintTextColor(0xffaaaaaa);e.setPadding(dp(20),dp(12),dp(20),dp(12));e.setSingleLine(true);
        if(number){e.setInputType(InputType.TYPE_CLASS_NUMBER);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});}return e;
    }
    void goalDialog(String id,Long old){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        EditText e=dialogField("Daily minutes (0–1440)",false);e.setInputType(InputType.TYPE_CLASS_NUMBER);if(old!=null)e.setText(String.valueOf(old));
        new AlertDialog.Builder(this).setTitle("Daily app usage goal").setMessage("This is a daily total reminder, not an enforced or per-app limit.").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{
            try{int n=Integer.parseInt(val(e));if(n<0||n>1440)throw new Exception();db.child("goals").child(id).setValue(n).addOnSuccessListener(x->msg("Goal saved.")).addOnFailureListener(this::error);}catch(Exception ex){msg("Enter 0 to 1440 minutes.");}
        }).show();
    }
    void planDialog(FirebaseUser u,String id,String key,String title,String hint){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        DatabaseReference ref=db.child("familyPlans").child(id).child(u.getUid()).child(key);
        ref.get().addOnSuccessListener(s->{if(!active)return;EditText e=dialogField(hint,false);e.setSingleLine(false);e.setMaxLines(4);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(240)});e.setText(s.exists()?s.getValue(String.class):"");
            new AlertDialog.Builder(this).setTitle(title).setMessage(hint).setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{String v=val(e);ref.setValue(v.isEmpty()?null:v).addOnSuccessListener(x->msg(title+" saved.")).addOnFailureListener(this::error);}).show();
        }).addOnFailureListener(this::error);
    }
    void parentLocation(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        db.child("familyLocations").child(id).child(u.getUid()).get().addOnSuccessListener(s->{
            if(!active)return;Double lat=s.child("lat").getValue(Double.class),lon=s.child("lon").getValue(Double.class);Long ts=s.child("updatedAt").getValue(Long.class);
            if(lat==null||lon==null||ts==null){new AlertDialog.Builder(this).setTitle("Location").setMessage("No location shared. Ask the child to open the child app and choose Share current location.").setPositiveButton("Close",null).show();return;}
            new AlertDialog.Builder(this).setTitle("Last shared location").setMessage(new Date(ts).toString()+"\nOne-time location, not live tracking.").setNegativeButton("Close",null).setPositiveButton("Open map",(d,i)->{try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("geo:"+lat+","+lon+"?q="+lat+","+lon)));}catch(Exception e){msg("No map app available.");}}).show();
        }).addOnFailureListener(this::error);
    }
    void stopInviteWatch(){if(inviteRef!=null&&inviteListener!=null)inviteRef.removeEventListener(inviteListener);inviteRef=null;inviteListener=null;}
    void parentPairDialog(FirebaseUser u,java.util.function.Consumer<String> connect){
        EditText e=dialogField("6-digit invitation code",true);e.setText(pendingCode);pendingCode="";
        new AlertDialog.Builder(this).setTitle("Connect child").setMessage("Open Kids 360 on the child's device and generate a code. Enter it here or open the invitation link. The child must confirm your verified email.").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Request connection",(d,i)->{
            String code=val(e);if(!code.matches("[0-9]{6}")){msg("Enter a 6-digit code.");return;}
            Map<String,Object> request=new HashMap<>();request.put("parent",u.getUid());request.put("email",u.getEmail());
            db.child("pairCodes").child(code).child("request").setValue(request).addOnSuccessListener(x->{waitingCode=code;msg("Request sent. Ask the child to confirm.");watchParentInvite(u,code,connect);}).addOnFailureListener(x->{msg("Code expired, unavailable, or already requested. Generate a new code.");});
        }).show();
    }
    void watchParentInvite(FirebaseUser u,String code,java.util.function.Consumer<String> connect){
        stopInviteWatch();inviteRef=db.child("pairCodes").child(code);
        inviteListener=new ValueEventListener(){public void onDataChange(DataSnapshot s){if(!active||inviteListener!=this)return;String parent=s.child("request").child("parent").getValue(String.class);String child=s.child("child").getValue(String.class);
            if(!s.exists()||!u.getUid().equals(parent)){waitingCode="";stopInviteWatch();msg("Invitation expired or cancelled.");return;}
            if(Boolean.TRUE.equals(s.child("accepted").getValue(Boolean.class))&&uidOk(child)){waitingCode="";stopInviteWatch();connect.accept(child);}
        }public void onCancelled(DatabaseError e){if(inviteListener==this){waitingCode="";stopInviteWatch();msg("Invitation expired or unavailable.");}}};
        inviteRef.addValueEventListener(inviteListener);
    }
    void shareInvite(String code){
        Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,"JAPZ Family 360 invitation (valid for 10 minutes). Open the parent app and enter code "+code+" or tap japzfamily://pair?code="+code+". The child must approve the request.");startActivity(Intent.createChooser(i,"Share family invitation"));
    }
    void createChildInvite(FirebaseUser u,TextView display){
        if(childCodeOwner.equals(u.getUid())&&!childCode.isEmpty()&&System.currentTimeMillis()<childCodeExpiry){showChildInvite(u,display);return;}
        String code=String.format(Locale.US,"%06d",new java.security.SecureRandom().nextInt(1000000));long expiry=System.currentTimeMillis()+600000L;
        Map<String,Object> v=new HashMap<>();v.put("child",u.getUid());v.put("expiresAt",expiry);v.put("accepted",false);
        db.child("pairCodes").child(code).setValue(v).addOnSuccessListener(x->{childCode=code;childCodeOwner=u.getUid();childCodeExpiry=expiry;if(active)showChildInvite(u,display);}).addOnFailureListener(x->msg("Could not create invitation. Check rules and try again."));
    }
    void showChildInvite(FirebaseUser u,TextView display){
        String code=childCode;display.setText("Invitation code: "+code+" • 10-minute validity");
        stopInviteWatch();inviteRef=db.child("pairCodes").child(code);
        inviteListener=new ValueEventListener(){public void onDataChange(DataSnapshot s){
            if(!active||inviteListener!=this)return;
            String parent=s.child("request").child("parent").getValue(String.class),email=s.child("request").child("email").getValue(String.class);
            if(!s.exists()){display.setText("Invitation cancelled");return;}
            if(uidOk(parent==null?"":parent)&&!Boolean.TRUE.equals(s.child("accepted").getValue(Boolean.class))&&System.currentTimeMillis()<childCodeExpiry){
                stopInviteWatch();
                new AlertDialog.Builder(MainActivity.this).setTitle("Confirm your parent").setMessage("Verified parent account: "+email+"\nOnly approve if this is your parent. Linking shares reports you choose to send and allows family reminders.").setNegativeButton("Reject",(d,i)->{db.child("pairCodes").child(code).removeValue();childCode="";display.setText("Invitation rejected");}).setPositiveButton("Approve",(d,i)->{
                    if(System.currentTimeMillis()>=childCodeExpiry){msg("Invitation expired.");return;}
                    autoShare=false;handler.removeCallbacks(tick);
                    Map<String,Object> changes=new HashMap<>();changes.put("links/"+u.getUid(),parent);changes.put("status/"+u.getUid(),null);changes.put("goals/"+u.getUid(),null);changes.put("pairCodes/"+code+"/accepted",true);
                    if(uidOk(childParent)){changes.put("familyPlans/"+u.getUid()+"/"+childParent,null);changes.put("familyLocations/"+u.getUid()+"/"+childParent,null);clearExtras(changes,u.getUid(),childParent);}
                    db.updateChildren(changes).addOnSuccessListener(x->{childCode="";render();msg("Family connected.");}).addOnFailureListener(MainActivity.this::error);
                }).setOnCancelListener(d->{childCode="";db.child("pairCodes").child(code).removeValue();display.setText("Invitation cancelled");}).show();
            }
        }public void onCancelled(DatabaseError e){if(inviteListener==this){stopInviteWatch();display.setText("Invitation unavailable");}}};
        inviteRef.addValueEventListener(inviteListener);
    }
    void childPlan(String id){
        if(!uidOk(childParent)){msg("Link a parent first.");return;}
        db.child("familyPlans").child(id).child(childParent).get().addOnSuccessListener(s->{if(!active)return;StringBuilder t=new StringBuilder();String[] keys={"restrictions","bedtime","school","task","reward","entertainment","available","blocked","safezone"};String[] labels={"Apps to avoid","Bedtime","School","Task","Reward","Entertainment apps","Always available (agreement)","Always blocked (agreement)","Home / school name"};for(int i=0;i<keys.length;i++){String v=s.child(keys[i]).getValue(String.class);if(v!=null)t.append(labels[i]).append(": ").append(v).append("\n\n");}
            new AlertDialog.Builder(this).setTitle("My family plan").setMessage(t.length()==0?"No reminders yet.":t.toString()).setPositiveButton("Close",null).show();
        }).addOnFailureListener(this::error);
    }
    void requestLocation(){
        if(BuildConfig.IS_PARENT||!uidOk(childParent)){msg("Link your parent first.");return;}
        String parent=childParent;
        new AlertDialog.Builder(this).setTitle("Share current location?").setMessage("Your linked parent can view this one-time location. No background tracking. You can erase it any time.").setNegativeButton("Cancel",null).setPositiveButton("Share",(d,i)->{
            locationParent=parent;
            if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,android.Manifest.permission.ACCESS_FINE_LOCATION},41);}else sendLocation();
        }).show();
    }
    @Override public void onRequestPermissionsResult(int req,String[] perms,int[] results){super.onRequestPermissionsResult(req,perms,results);if(req==41&&active){if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED)sendLocation();else msg("Location permission not granted.");}}
    @SuppressWarnings("MissingPermission") void sendLocation(){
        FirebaseUser u=auth.getCurrentUser();String parent=locationParent;
        if(locationBusy||!active||u==null||!parent.equals(childParent)||!uidOk(parent))return;
        android.location.LocationManager lm=(android.location.LocationManager)getSystemService(LOCATION_SERVICE);
        if(lm==null){msg("Location unavailable.");return;}
        android.location.Location best=null;
        try{for(String provider:lm.getProviders(true)){android.location.Location l=lm.getLastKnownLocation(provider);if(l!=null&&(best==null||l.getTime()>best.getTime()))best=l;}}catch(SecurityException e){msg("Location permission unavailable.");return;}
        if(best==null||System.currentTimeMillis()-best.getTime()>120000L){msg("No recent location fix. Enable location and try again outdoors or after opening Maps.");return;}
        final android.location.Location loc=best;String id=u.getUid();locationBusy=true;
        Map<String,Object> data=new HashMap<>();data.put("lat",loc.getLatitude());data.put("lon",loc.getLongitude());data.put("updatedAt",ServerValue.TIMESTAMP);
        db.child("familyLocations").child(id).child(parent).setValue(data).addOnCompleteListener(t->{locationBusy=false;if(active)msg(t.isSuccessful()?"Location shared.":"Could not share location.");});
    }
    void childStart(){
        shell("Your device, your family.");
        label("This visible app can share your total daily screen-time minutes with a parent you choose. You can share manually or enable updates while this screen is open. App names remain on your device. You can separately share a recent location only after confirmation, or erase it. You can stop sharing or unlink at any time.",16,white);
        button("Continue and create device account",()->{busy=true;auth.signInAnonymously().addOnSuccessListener(x->render()).addOnFailureListener(this::error);});
    }
    void child(FirebaseUser u){
        shell("Child dashboard  •  My wellbeing");
        String id=u.getUid();childParent="";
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
        TextView invite=label("Create a 6-digit pairing invitation",16,gold);
        button("Generate pairing code",()->createChildInvite(u,invite));
        button("Share invitation link",()->{if(childCode.isEmpty()||!u.getUid().equals(childCodeOwner)||System.currentTimeMillis()>=childCodeExpiry){msg("Generate a new code first.");return;}shareInvite(childCode);});
        button("Cancel invitation",()->{if(!childCode.isEmpty()&&u.getUid().equals(childCodeOwner)){db.child("pairCodes").child(childCode).removeValue();childCode="";stopInviteWatch();invite.setText("Invitation cancelled");}});
        if(!childCode.isEmpty()&&u.getUid().equals(childCodeOwner)&&System.currentTimeMillis()<childCodeExpiry)showChildInvite(u,invite);
        button("Show child pairing ID",()->new AlertDialog.Builder(this).setTitle("Child pairing ID").setMessage(id+"\nShare privately with your parent.").setPositiveButton("Copy",(d,w)->copy("Child ID",id)).setNegativeButton("Close",null).show());
        TextView linked=label("Checking link…",15,white);
        EditText parent=field("Parent ID",false);
        Switch automatic=new Switch(this);automatic.setText("Auto share while this app is open");automatic.setTextColor(white);automatic.setPadding(0,dp(12),0,dp(12));body.addView(automatic);automatic.setEnabled(false);
        automatic.setOnCheckedChangeListener((v,on)->{
            handler.removeCallbacks(tick);autoShare=false;
            if(!on){msg("Automatic sharing stopped.");return;}
            new AlertDialog.Builder(this).setTitle("Enable visible automatic sharing?").setMessage("While this app is open, share only total screen-time minutes with your linked parent every minute. No app names or location are sent. Leaving this app stops sharing.").setNegativeButton("Cancel",(d,w)->automatic.setChecked(false)).setOnCancelListener(d->automatic.setChecked(false)).setPositiveButton("Enable",(d,w)->{if(active&&automatic.isChecked()){autoShare=true;handler.post(tick);msg("Automatic sharing is on while this app is open.");}}).show();
        });
        watch(db.child("links").child(id),s->{childParent=s.exists()?s.getValue(String.class):"";if(childParent==null)childParent="";linked.setText(s.exists()?"Parent linked":"Not linked");automatic.setEnabled(s.exists());if(!s.exists())automatic.setChecked(false);},()->{childParent="";linked.setText("Connection unavailable");automatic.setChecked(false);automatic.setEnabled(false);});
        button("Link parent",()->{String pId=val(parent);if(!uidOk(pId)||pId.equals(id)){msg("Enter a valid parent ID.");return;}new AlertDialog.Builder(this).setTitle("Link this parent?").setMessage("Confirm the ID belongs to your parent. Relinking removes the previous report and goal.").setNegativeButton("Cancel",null).setPositiveButton("Link",(d,w)->{automatic.setChecked(false);Map<String,Object> updates=new HashMap<>();updates.put("links/"+id,pId);updates.put("status/"+id,null);updates.put("goals/"+id,null);if(uidOk(childParent)){updates.put("familyPlans/"+id+"/"+childParent,null);updates.put("familyLocations/"+id+"/"+childParent,null);clearExtras(updates,id,childParent);}db.updateChildren(updates).addOnSuccessListener(x->render()).addOnFailureListener(this::error);}).show();});
        button("Share today's minutes once",()->{Integer m=minutes();if(m==null)return;measured[0]=m;paint.run();new AlertDialog.Builder(this).setTitle("Share "+m+" minutes?").setMessage("Only total minutes and report time go to your linked parent.").setNegativeButton("Cancel",null).setPositiveButton("Share",(d,w)->shareNow(id,true)).show();});
        button("Unlink and erase shared report",()->new AlertDialog.Builder(this).setTitle("Unlink parent?").setMessage("Stop sharing and remove the existing report and goal.").setNegativeButton("Cancel",null).setPositiveButton("Unlink",(d,w)->{automatic.setChecked(false);Map<String,Object> updates=new HashMap<>();updates.put("links/"+id,null);updates.put("status/"+id,null);updates.put("goals/"+id,null);db.updateChildren(updates).addOnSuccessListener(x->render()).addOnFailureListener(this::error);}).show());
        button("My family plan",()->childPlan(id));
        button("My assigned task",()->childTask(id));
        button("Share app usage & daily history",()->shareDetailedUsage(id));
        button("Erase shared app usage & history",()->{if(uidOk(childParent)){Map<String,Object> changes=new HashMap<>();changes.put("sharedApps/"+id+"/"+childParent,null);changes.put("dailyHistory/"+id+"/"+childParent,null);db.updateChildren(changes).addOnSuccessListener(x->msg("Shared details erased.")).addOnFailureListener(this::error);}});
        button("Share current location",()->requestLocation());
        button("Erase shared location",()->{if(uidOk(childParent))db.child("familyLocations").child(id).child(childParent).removeValue().addOnSuccessListener(x->msg("Shared location erased.")).addOnFailureListener(this::error);});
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
