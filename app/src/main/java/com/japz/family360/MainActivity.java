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
    private final int gold=0xffe4bd65, white=0xfffaf7ef, dark=0xff0c0b09;
    private LinearLayout body, root;
    private int parentTab=0, childTab=0;
    private String settingsVerifiedParent="";
    private int settingsPinEpoch=0;
    private boolean setupDeferred=false, setupAuthorized=false;
    private String parentToken="", pendingParentToken="";
    private DatabaseReference parentInviteRef;
    private ValueEventListener parentInviteListener;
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
    private Runnable liveDashboardPulse;
    private String liveShareParent="";
    private Dialog liveLocationDialog;

    private UpdateController updater;
    void checkForUpdate(boolean manual){if(updater!=null)updater.check(manual);}
    private boolean active=false, autoShare=false, sharePending=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayList<DatabaseReference> watchedRefs=new ArrayList<>();
    private final ArrayList<ValueEventListener> watchedListeners=new ArrayList<>();
    private final Runnable tick=new Runnable(){public void run(){if(active && autoShare && !BuildConfig.IS_PARENT){FirebaseUser u=auth.getCurrentUser();if(u!=null&&u.isAnonymous())shareNow(u.getUid(),false);handler.postDelayed(this,60000);}}};
    void clearWatch(){if(liveDashboardPulse!=null){handler.removeCallbacks(liveDashboardPulse);liveDashboardPulse=null;}for(int i=0;i<watchedRefs.size();i++)watchedRefs.get(i).removeEventListener(watchedListeners.get(i));watchedRefs.clear();watchedListeners.clear();}
    void watch(DatabaseReference ref,java.util.function.Consumer<DataSnapshot> data,Runnable denied){
        ValueEventListener l=new ValueEventListener(){public void onDataChange(DataSnapshot s){if(active&&watchedListeners.contains(this))data.accept(s);}public void onCancelled(DatabaseError e){if(active&&watchedListeners.contains(this))denied.run();}};
        watchedRefs.add(ref);watchedListeners.add(l);ref.addValueEventListener(l);
    }
    @Override protected void onStart(){super.onStart();active=true;render();checkForUpdate(false);}
    @Override protected void onStop(){active=false;resetSettingsPin();if(liveLocationDialog!=null){liveLocationDialog.dismiss();liveLocationDialog=null;}stopParentLinkWatch();stopInviteWatch();if(updater!=null)updater.stop();autoShare=false;handler.removeCallbacks(tick);clearWatch();super.onStop();}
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
        if(intent==null||intent.getData()==null)return;
        android.net.Uri uri=intent.getData();
        if(!BuildConfig.IS_PARENT&&"japzfamily".equals(uri.getScheme())&&"join".equals(uri.getHost())){String t=uri.getQueryParameter("token");if(t!=null&&t.matches("[a-f0-9]{32}"))pendingParentToken=t;}
        if(BuildConfig.IS_PARENT&&"japzfamily".equals(uri.getScheme())&&"pair".equals(uri.getHost())){
            String code=uri.getQueryParameter("code");if(code!=null&&code.matches("[0-9]{6}"))pendingCode=code;
        }
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);readInvite(intent);if(active)render();}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==91&&updater!=null)updater.resumeInstall();if(request==73){if(result==RESULT_OK)startFirewall();else getSharedPreferences("family_control",0).edit().remove("vpn_parent").apply();if(active)render();}}
    boolean updateScreenActive(){return active&&!isFinishing()&&!isDestroyed();}
    int dp(int n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    void shell(String subtitle){
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(dark);
        body=new LinearLayout(this); body.setOrientation(1);
        body.setPadding(dp(16),dp(18),dp(16),dp(24));
        scroll.addView(body); root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(dark);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER_VERTICAL);brand.setPadding(0,dp(4),0,dp(8));
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.japz_mark);mark.setContentDescription("JAPZ family shield");brand.addView(mark,new LinearLayout.LayoutParams(dp(42),dp(42)));
        TextView brandText=graphicText(BuildConfig.IS_PARENT?"Family 360":"Kids 360",25,white,true);brandText.setPadding(dp(8),0,0,0);brand.addView(brandText,new LinearLayout.LayoutParams(0,-2,1));
        brand.addView(graphicText("V"+BuildConfig.VERSION_CODE,12,gold,false));body.addView(brand);
        label(subtitle,16,white);
        status=label("",14,gold);
        if(BuildConfig.IS_PARENT){TextView updates=label("Check for updates",13,gold);updates.setContentDescription("Check for application updates");updates.setOnClickListener(v->checkForUpdate(true));}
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
        b.setBackground(goldButton());b.setTypeface(null,Typeface.BOLD);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(50));p.setMargins(0,dp(6),0,dp(6));body.addView(b,p);
        b.setOnClickListener(v->{if(!busy)r.run();});
    }
    void msg(String s){if(status!=null)status.setText(s);}
    void error(Exception e){busy=false;android.util.Log.w("JAPZ","Operation failed",e);String detail=e==null?"":String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);msg(detail.contains("permission denied")?"Firebase denied this operation. Check published rules and family link.":detail.contains("network")||detail.contains("disconnected")?"Connection unavailable. Check internet.":"Could not complete. Check connection, permissions and configuration.");}
    String val(EditText e){return e.getText().toString().trim();}
    boolean uidOk(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{20,128}");}
    void copy(String title,String value){((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(title,value));msg("Copied. Share only with your family member.");}
    void render(){
        clearWatch(); stopParentLinkWatch(); stopInviteWatch(); autoShare=false; handler.removeCallbacks(tick); busy=false; FirebaseUser u=auth.getCurrentUser();
        if(BuildConfig.IS_PARENT){if(u==null||u.isAnonymous())login();else if(!u.isEmailVerified())verify(u);else parent(u);}
        else {if(u==null)childStart();else if(u.isAnonymous())child(u);else {auth.signOut();childStart();}}
    }
    void login(){
        shell("Parent sign in • "+BuildConfig.VERSION_NAME);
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
        LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(14),dp(10),dp(14),dp(12));
        p.setBackground(premiumCard());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(5));body.addView(p,lp);return p;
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
            if(used!=null&&goal!=null&&goal>=0&&fresh){paint.setShader(new android.graphics.SweepGradient(x,y,new int[]{0xff9b65ff,0xfff6c34e,0xffffde78,0xff9b65ff},null));float ratio=goal==0?1f:Math.min(1f,used/(float)goal);c.drawArc(x-rad,y-rad,x+rad,y+rad,-90,360*ratio,false,paint);paint.setShader(null);}
            paint.setStyle(android.graphics.Paint.Style.FILL);paint.setTextAlign(android.graphics.Paint.Align.CENTER);paint.setColor(white);paint.setTextSize(dp(23));c.drawText(used==null?"—":duration(used),x,y+dp(2),paint);
            paint.setColor(0xffb0b0b0);paint.setTextSize(dp(12));c.drawText(!fresh&&used!=null?"Earlier report":goal==null?"No daily limit":goal<0?"Unlimited":"of "+duration(goal),x,y+dp(25),paint);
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
        String[] labels={"Home","Reports","Tasks","Map","More","Devices"};String[] symbols={"⌂","▥","✓","◎","⋯","▯"};int[] order={0,5,1,4};
        for(int j=0;j<order.length;j++){final int i=order[j],index=i;LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);cell.setGravity(Gravity.CENTER);
            TextView icon=cardText(cell,symbols[i],22,i==parentTab?gold:0xff999999,true);icon.setGravity(Gravity.CENTER);icon.setPadding(0,0,0,0);
            TextView name=cardText(cell,labels[i],11,i==parentTab?gold:0xffaaaaaa,false);name.setGravity(Gravity.CENTER);name.setPadding(0,0,0,0);
            row.addView(cell,new LinearLayout.LayoutParams(0,-1,1));cell.setContentDescription(labels[i]);cell.setFocusable(true);cell.setOnClickListener(v->{parentTab=index;render();});
        }
    }
    GradientDrawable premiumCard(){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff302719,0xff18141c,0xff21142f});d.setCornerRadius(dp(19));d.setStroke(dp(1),0xff92703b);return d;}
    GradientDrawable goldButton(){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xffffe5a0,0xffe4bd65,0xffb98a35});d.setCornerRadius(dp(14));d.setStroke(dp(1),0xffffdc8b);return d;}
    TextView graphicText(String text,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(text);t.setTextColor(color);t.setTextSize(size);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    Button graphicButton(String title,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(dark);b.setTypeface(null,Typeface.BOLD);b.setTextSize(14);b.setMinHeight(0);b.setMinimumHeight(0);b.setBackground(goldButton());b.setOnClickListener(v->action.run());return b;}
    void sectionCard(String title,String description,String action,Runnable run){
        LinearLayout p=panel(),row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        int k=title.contains("PIN")?0:title.toLowerCase(Locale.ROOT).contains("apps")?2:title.contains("Bedtime")?3:title.toLowerCase(Locale.ROOT).contains("location")?1:title.toLowerCase(Locale.ROOT).contains("task")?6:5;
        row.addView(new FeatureIcon(k),new LinearLayout.LayoutParams(dp(32),dp(32)));
        LinearLayout words=new LinearLayout(this);words.setOrientation(1);words.setPadding(dp(12),0,dp(8),0);cardText(words,title,16,white,true);TextView detail=cardText(words,description,12,0xffc8c3b8,false);detail.setPadding(0,0,0,0);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(graphicText("›",26,gold,true));p.addView(row);p.setContentDescription(title+", "+action);p.setFocusable(true);p.setOnClickListener(v->run.run());
    }
    String secondsLabel(long sec){long n=Math.max(0,sec);return n>=3600?(n/3600)+"h "+((n%3600)/60)+"m "+(n%60)+"s":(n/60)+"m "+(n%60)+"s";}
    Button coloredAction(String text,int bg,int border,Runnable run){Button b=graphicButton(text,run);b.setTextColor(white);GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{bg,0xff18141b});d.setCornerRadius(dp(13));d.setStroke(dp(1),border);b.setBackground(d);return b;}
    void sendFamilyCommand(FirebaseUser u,String id,String key){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        String title=key.equals("lockAt")?"Lock screen once?":"Return active app to Home?";
        new AlertDialog.Builder(this).setTitle(title).setMessage(key.equals("lockAt")?"Android's normal unlock and emergency access remain available.":"Only an eligible foreground app is dismissed. This is not Android force-stop.").setNegativeButton("Cancel",null).setPositiveButton("Send",(d,i)->controls(u,id).child(key).setValue(ServerValue.TIMESTAMP).addOnSuccessListener(x->msg("Command sent. Child service must be active.")).addOnFailureListener(this::error)).show();
    }
    void pauseAppsDialog(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}DatabaseReference ref=controls(u,id).child("paused");
        ref.get().addOnSuccessListener(data->{if(!active)return;boolean old=Boolean.TRUE.equals(data.getValue(Boolean.class));new AlertDialog.Builder(this).setTitle(old?"Resume eligible apps?":"Pause eligible apps?").setMessage("Always Allow and protected system apps remain usable. Other app-specific limits still apply.").setNegativeButton("Cancel",null).setPositiveButton(old?"Resume":"Pause",(d,i)->ref.setValue(!old).addOnSuccessListener(x->msg("Pause policy saved.")).addOnFailureListener(this::error)).show();}).addOnFailureListener(this::error);
    }
    void extraTimeDialog(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}int[] minutes={5,10,15,30};new AlertDialog.Builder(this).setTitle("Temporary extra time").setItems(new String[]{"5 minutes","10 minutes","15 minutes","30 minutes","Cancel extra time"},(d,i)->{
            DatabaseReference ref=controls(u,id).child("extraTime");if(i==4){ref.removeValue().addOnSuccessListener(x->msg("Extra time cancelled.")).addOnFailureListener(this::error);return;}
            Map<String,Object> v=new HashMap<>();v.put("at",ServerValue.TIMESTAMP);v.put("minutes",minutes[i]);ref.setValue(v).addOnSuccessListener(x->msg("Extra time granted. Per-app restrictions remain active.")).addOnFailureListener(this::error);
        }).show();
    }
    void alwaysAllowDialog(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}DatabaseReference ref=controls(u,id).child("alwaysAllow");
        db.child("installedApps").child(id).child(u.getUid()).child("apps").get().addOnSuccessListener(inv->ref.get().addOnSuccessListener(old->{
            if(!active)return;ArrayList<String> keys=new ArrayList<>(),names=new ArrayList<>();
            for(DataSnapshot a:inv.getChildren()){String name=a.child("name").getValue(String.class);if(Boolean.TRUE.equals(a.child("controllable").getValue(Boolean.class))&&name!=null&&a.getKey()!=null){keys.add(a.getKey());names.add(name);}}
            if(keys.isEmpty()){msg("No eligible apps yet. Enable child inventory sharing.");return;}
            boolean[] checked=new boolean[keys.size()];for(int i=0;i<keys.size();i++)checked[i]=Boolean.TRUE.equals(old.child(keys.get(i)).getValue(Boolean.class));
            new AlertDialog.Builder(this).setTitle("Always allow apps").setMultiChoiceItems(names.toArray(new String[0]),checked,(d,i,on)->checked[i]=on).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{Map<String,Object> chosen=new HashMap<>();for(int j=0;j<keys.size();j++)if(checked[j])chosen.put(keys.get(j),true);Map<String,Object> updates=new HashMap<>();updates.put("alwaysAllow",chosen.isEmpty()?null:chosen);for(String key:chosen.keySet())updates.put("apps/"+key+"/blocked",false);controls(u,id).updateChildren(updates).addOnSuccessListener(x->msg("Always Available list saved.")).addOnFailureListener(this::error);}).show();
        }).addOnFailureListener(this::error)).addOnFailureListener(this::error);
    }
    @Override public void onBackPressed(){
        if(!BuildConfig.IS_PARENT){
            if(childTab!=0){resetSettingsPin();childTab=0;render();}
            else moveTaskToBack(true);
            return;
        }
        if(parentTab!=0){parentTab=0;render();}else super.onBackPressed();
    }
    void controlHealthCard(FirebaseUser u){
        String p=childParent;if(!uidOk(p))return;
        SharedPreferences cfg=getSharedPreferences("family_control",0),diag=getSharedPreferences("control_diagnostic",0);
        boolean consent=p.equals(cfg.getString("parent","")),access=hasAccessibility(),configured=accessibilityConfigured(),usage=hasUsageAccess();
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel("family_control");
        boolean notifications=nm.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
        long age=System.currentTimeMillis()-diag.getLong("heartbeat",0);boolean fresh=age>=0&&age<15000L&&diag.getBoolean("bound",false)&&diag.getInt("diagnosticVersion",0)==BuildConfig.VERSION_CODE;
        LinearLayout card=panel();cardText(card,"Control connection",19,gold,true);
        healthLine(card,"Family controls consent",consent);healthLine(card,"Android permission configured",configured);healthLine(card,"Android reports enabled service",access);healthLine(card,"Service bound and reporting",fresh);healthLine(card,"Usage access",usage);healthLine(card,"Notifications",notifications);healthLine(card,"Service heartbeat",fresh&&consent&&access);healthLine(card,"Firebase connected",fresh&&diag.getBoolean("online",false));healthLine(card,"Policy loaded",fresh&&diag.getBoolean("ready",false)&&diag.getBoolean("linked",false));
        String state=fresh?diag.getString("state","Checking service"):configured?"Permission ON • service not reporting":"Permission not detected • check Android settings";
        cardText(card,state,13,white,true);
        if(fresh&&diag.contains("report"))cardText(card,diag.getString("report",""),12,0xffc8c3b8,false);
        if(diag.contains("lifecycle"))cardText(card,"Last lifecycle: "+diag.getString("lifecycle","")+" • "+new Date(diag.getLong("lifecycleAt",0)),12,0xffc8c3b8,false);
        if(diag.contains("lastError"))cardText(card,"Last error: "+diag.getString("lastError","")+" • "+new Date(diag.getLong("lastErrorAt",0)),12,gold,false);
        if(configured&&!fresh)cardText(card,"Android has enabled the permission but no recent service callback was received. Try a manual service restart in Android Settings. If it recurs, share this diagnostic screen.",13,white,false);
        Button repair=graphicButton("Repair control setup",()->withParentPin(u,()->{setupAuthorized=true;setupDeferred=false;getSharedPreferences("family_setup",0).edit().remove("complete").apply();render();}));card.addView(repair,new LinearLayout.LayoutParams(-1,dp(44)));
        Button refresh=appsAction("Refresh status",false,()->render());card.addView(refresh,new LinearLayout.LayoutParams(-1,dp(42)));
        if(!configured||!access||!fresh){Button open=graphicButton("Open Android Accessibility",()->{try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}catch(Exception e){msg("Open Accessibility in Android Settings.");}});card.addView(open,new LinearLayout.LayoutParams(-1,dp(44)));cardText(card,"Select JAPZ Family Controls and enable Use service. If already enabled but not reporting, review the service in Android settings.",12,white,false);}
        Button battery=appsAction("Battery / app settings",false,()->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));}catch(Exception e){msg("Open Android App info manually.");}});card.addView(battery,new LinearLayout.LayoutParams(-1,dp(42)));cardText(card,"On POCO / Xiaomi, review Battery saver and Autostart in Android settings. Only change these with the device user's agreement.",12,0xffc8c3b8,false);
        boolean off=p.equals(cfg.getString("offline_parent",""));Switch offline=new Switch(this);offline.setText("Allow 5-minute offline limits");offline.setTextColor(white);offline.setChecked(off);card.addView(offline);cardText(card,"Only previously loaded limits during a brief connection loss. No offline remote commands. Stop controls anytime.",12,0xffc8c3b8,false);offline.setOnCheckedChangeListener((v,on)->{if(!on){cfg.edit().remove("offline_parent").apply();return;}new AlertDialog.Builder(this).setTitle("Continue agreed limits briefly offline?").setMessage("Keep existing family app restrictions active for up to five minutes after a connection interruption, while the visible service remains running. You can stop at any time.").setNegativeButton("Cancel",(d,j)->offline.setChecked(false)).setOnCancelListener(d->offline.setChecked(false)).setPositiveButton("Agree",(d,j)->{if(p.equals(childParent))cfg.edit().putString("offline_parent",p).apply();}).show();});
        if(!notifications)cardText(card,"Allow the Family Controls notification channel in Android app notification settings.",12,0xffc8c3b8,false);
    }
    void healthLine(LinearLayout card,String label,boolean ok){
        cardText(card,(ok?"✓  ":"○  ")+label,13,ok?0xff83d7a2:0xffe4bd65,false);
    }
    void sharingStatusCard(FirebaseUser u){
        String p=childParent;if(!uidOk(p))return;
        SharedPreferences prefs=getSharedPreferences("family_control",0);
        LinearLayout card=panel();cardText(card,"Family sharing",17,gold,true);
        boolean usage=p.equals(prefs.getString("live_usage_parent",""));
        long now=System.currentTimeMillis();SharedPreferences ls=getSharedPreferences("live_location_status",0);
        boolean loc=p.equals(ls.getString("parent",""))&&ls.getLong("until",0)>now&&now-ls.getLong("heartbeat",0)>=0&&now-ls.getLong("heartbeat",0)<15000L;
        cardText(card,usage?"● Live usage enabled":"○ Live usage off",14,usage?0xff83d7a2:0xffc8c3b8,true);
        cardText(card,loc?"● Location session active":"○ Location not sharing",14,loc?0xff83d7a2:0xffc8c3b8,true);
        if(loc)cardText(card,"Session ends "+new java.text.SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(ls.getLong("until",0))),12,white,false);
        Button setup=graphicButton("Sharing setup",()->sharingSetup(u));card.addView(setup,new LinearLayout.LayoutParams(-1,dp(42)));
        Button safety=appsAction("Safety & privacy",false,()->safetyDialog(u));card.addView(safety,new LinearLayout.LayoutParams(-1,dp(42)));
        // The card's status is a snapshot; refresh when returning to the app.
        cardText(card,"Location sharing stays visible in Android notifications. Stop anytime.",11,0xffc8c3b8,false);
    }
    void sharingSetup(FirebaseUser u){
        String p=childParent;if(!uidOk(p)||!active)return;
        SharedPreferences prefs=getSharedPreferences("family_control",0);
        LinearLayout layout=appsSurface();appsHeader(layout,"Family sharing setup","Review with your parent");
        LinearLayout usageCard=nestedCard(layout);CheckBox usage=new CheckBox(this);usage.setText("Enable automatic live usage");usage.setTextColor(white);usage.setChecked(p.equals(prefs.getString("live_usage_parent","")));usageCard.addView(usage);
        cardText(usageCard,"Shares eligible-app use, app name and session time automatically while family controls are active. No messages or screen contents.",12,0xffc8c3b8,false);
        LinearLayout locationCard=nestedCard(layout);CheckBox loc=new CheckBox(this);loc.setText("Start live location session");loc.setTextColor(white);loc.setChecked(false);locationCard.addView(loc);
        cardText(locationCard,"Share for one hour, even when leaving the app. Android location permission and notifications are required. The parent map provider receives map tile requests around the location. No travel history. You can stop at any time.",12,0xffc8c3b8,false);
        Dialog[] d={null};appsFooter(layout,appsAction("Not now",false,()->d[0].dismiss()),appsAction("Apply",true,()->{
            if(!active||!p.equals(childParent)){d[0].dismiss();return;}
            if(usage.isChecked())prefs.edit().putString("live_usage_parent",p).apply();else{prefs.edit().remove("live_usage_parent").remove("offline_parent").apply();db.child("liveUsage").child(u.getUid()).child(p).removeValue();}
            boolean start=loc.isChecked();d[0].dismiss();
            if(start){
                if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){msg("Enable notifications before starting location.");return;}
                liveShareParent=p;
                if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,android.Manifest.permission.ACCESS_FINE_LOCATION},74);else beginLiveShare();
            }else{render();msg("Sharing preferences saved.");}
        }));d[0]=appsDialog(layout,false);
    }
    void safetyDialog(FirebaseUser u){
        String p=childParent;if(!uidOk(p))return;
        new AlertDialog.Builder(this).setTitle("Safety & privacy").setMessage("You can stop sharing or family controls without a PIN. Phone, emergency access and Android settings remain available.").setItems(new String[]{"Stop live location","Stop live usage sharing","Stop all family controls","Back to phone Home"},(d,i)->{
            if(i==0){stopLiveShare();render();msg("Location sharing stopped.");}
            else if(i==1){getSharedPreferences("family_control",0).edit().remove("live_usage_parent").remove("offline_parent").apply();db.child("liveUsage").child(u.getUid()).child(p).removeValue();render();msg("Live usage sharing stopped.");}
            else if(i==2)stopChildControls(u);
            else moveTaskToBack(true);
        }).setNegativeButton("Close",null).show();
    }
    void stopChildControls(FirebaseUser u){
        String p=childParent;setupDeferred=true;
        getSharedPreferences("family_control",0).edit().remove("parent").remove("vpn_parent").remove("inventory_parent").remove("live_usage_parent").remove("offline_parent").apply();
        getSharedPreferences("family_setup",0).edit().remove("complete").apply();
        stopService(firewallIntent());stopLiveShare();if(uidOk(p))db.child("liveUsage").child(u.getUid()).child(p).removeValue();
        resetSettingsPin();childTab=0;render();msg("Controls stopped. Android settings remain available.");
    }
    void liveUsageConsentCard(FirebaseUser u){
        String p=childParent;if(!uidOk(p))return;SharedPreferences prefs=getSharedPreferences("family_control",0);boolean on=p.equals(prefs.getString("live_usage_parent",""));
        sectionCard("Live usage sharing",on?"Sharing is enabled. Tap to stop.":"Share today's eligible app use and current app name with your linked parent. No messages or screen contents.","Manage",()->{
            if(on){prefs.edit().remove("live_usage_parent").remove("offline_parent").apply();db.child("liveUsage").child(u.getUid()).child(p).removeValue();render();return;}
            new AlertDialog.Builder(this).setTitle("Share live app usage?").setMessage("Your linked parent can see today's eligible-app use, current eligible app name and approximate session time while the visible family controls service is active. No screen images, text or messages are read. Stop sharing at any time.").setNegativeButton("Cancel",null).setPositiveButton("Agree",(d,i)->{prefs.edit().putString("live_usage_parent",p).apply();render();}).show();
        });
    }
    void childLimitCard(FirebaseUser u){
        SharedPreferences p=getSharedPreferences("family_limit_display",0);long age=System.currentTimeMillis()-p.getLong("updated",0);if(!childParent.equals(p.getString("parent",""))||age<0||age>15000||!p.getBoolean("limited",false))return;
        LinearLayout card=panel();ImageView hero=new ImageView(this);hero.setImageResource(R.drawable.limit_hero);card.addView(hero,new LinearLayout.LayoutParams(-1,dp(135)));
        boolean bedtime=p.getBoolean("bedtime",false);TextView heading=cardText(card,bedtime?"Bedtime active":p.getBoolean("paused",false)?"Apps paused":"Daily limit reached",25,gold,true);heading.setGravity(Gravity.CENTER);
        cardText(card,bedtime?"Eligible apps are restricted until "+clockLabel(p.getInt("bedtimeEnd",420))+". Phone, emergency access and safety controls remain available.":"You can still use permitted apps, phone calls and emergency access.",14,white,false).setGravity(Gravity.CENTER);
        if(!bedtime){LinearLayout values=nestedCard(card);cardText(values,"Entertainment limit  •  "+(p.getLong("limit",-1)<0?"Unlimited":duration(p.getLong("limit",0))),15,white,true);cardText(values,"Entertainment used  •  "+duration(p.getLong("used",0)),15,gold,true);
        cardText(card,"Always Allow apps",16,0xff83d7a2,true);
        Set<String> allowed=p.getStringSet("allowed",Collections.emptySet());android.content.pm.PackageManager pm=getPackageManager();
        for(String pkg:allowed){try{Intent launch=pm.getLaunchIntentForPackage(pkg);if(launch==null)continue;String name=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();Button app=appsAction(name,false,()->{try{startActivity(launch);}catch(Exception ex){msg("App unavailable.");}});card.addView(app,new LinearLayout.LayoutParams(-1,dp(42)));}catch(Exception ignored){}}
        }
        Button phone=appsAction("Phone / emergency access",false,()->{try{startActivity(new Intent(Intent.ACTION_DIAL));}catch(Exception ex){msg("Phone app unavailable.");}});card.addView(phone,new LinearLayout.LayoutParams(-1,dp(42)));
        if(bedtime){handler.postDelayed(new Runnable(){public void run(){if(!active||!card.isAttachedToWindow())return;long age=System.currentTimeMillis()-p.getLong("updated",0);if(!p.getBoolean("bedtime",false)||age<0||age>15000){card.setVisibility(View.GONE);return;}handler.postDelayed(this,3000);}},3000);}
    }
    final class DashboardBlock extends LinearLayout {
        final FirebaseUser user;final Button action,edit;final TextView detail,limitText,remaining,availableTime,blockedTime;
        final LinearLayout entertainmentRows,availableRows,blockedRows;
        final Switch autoBlock;
        String child="";boolean loaded=false,blocked=false,saving=false,painting=false;int generation=0;
        DataSnapshot config,inventory,report;
        DashboardBlock(FirebaseUser u){
            super(MainActivity.this);user=u;setOrientation(1);
            LinearLayout entertainment=nestedCard(this);GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff38214e,0xff241b33,0xff19161c});gradient.setCornerRadius(dp(19));gradient.setStroke(dp(1),gold);entertainment.setBackground(gradient);
            TextView title=cardText(entertainment,"◷  Entertainment limit   ›",21,gold,true);title.setOnClickListener(v->openCategory(2));cardText(entertainment,"Shared limit for games, videos, social media and other eligible apps.",13,white,false);
            entertainmentRows=new LinearLayout(MainActivity.this);entertainmentRows.setOrientation(1);entertainment.addView(entertainmentRows);
            LinearLayout limitRow=new LinearLayout(MainActivity.this);limitRow.setGravity(Gravity.CENTER_VERTICAL);limitText=graphicText("No limit saved",20,white,true);limitRow.addView(limitText,new LinearLayout.LayoutParams(0,-2,1));edit=appsAction("Edit",true,()->editLimit());limitRow.addView(edit,new LinearLayout.LayoutParams(dp(72),dp(44)));entertainment.addView(limitRow);
            remaining=cardText(entertainment,"Awaiting usage",13,0xffd6c4e8,false);detail=cardText(entertainment,"Select a linked child",12,white,false);
            action=coloredAction("BLOCK",0xff541c2b,0xffdf737e,()->toggle());entertainment.addView(action,new LinearLayout.LayoutParams(-1,dp(54)));
            autoBlock=new Switch(MainActivity.this);autoBlock.setText("Block when the limit is reached");autoBlock.setTextColor(white);autoBlock.setPadding(0,dp(8),0,dp(8));entertainment.addView(autoBlock);autoBlock.setOnCheckedChangeListener((v,on)->{if(!painting&&loaded&&!saving&&uidOk(child)){Map<String,Object> m=new HashMap<>();m.put("blockAtLimit",on);save(m);}});
            LinearLayout available=nestedCard(this);TextView av=cardText(available,"✓  Always available   ›",20,0xff83d7a2,true);av.setOnClickListener(v->openCategory(3));availableTime=cardText(available,"Awaiting usage",13,white,false);availableRows=new LinearLayout(MainActivity.this);availableRows.setOrientation(1);available.addView(availableRows);
            Button manage=appsAction("Manage Always Available",false,()->alwaysAllowDialog(user,child));available.addView(manage,new LinearLayout.LayoutParams(-1,dp(42)));cardText(available,"Exempt from the entertainment limit and group block. Essential services stay protected; individual restrictions still apply.",11,0xffc8c3b8,false);
            LinearLayout denied=nestedCard(this);TextView de=cardText(denied,"⊘  Always blocked   ›",20,0xffef9b9b,true);de.setOnClickListener(v->openCategory(4));blockedTime=cardText(denied,"Awaiting apps",13,white,false);blockedRows=new LinearLayout(MainActivity.this);blockedRows.setOrientation(1);denied.addView(blockedRows);
            Button all=appsAction("Manage all app categories",false,()->openCategory(1));denied.addView(all,new LinearLayout.LayoutParams(-1,dp(42)));paint();
        }
        void openCategory(int filter){if(!uidOk(child)){msg("Connect a child first.");return;}installedApps(user,child,"",filter);}
        void reset(){generation++;child="";loaded=false;blocked=false;saving=false;config=null;inventory=null;report=null;detail.setText("Select a linked child");paint();}
        void bind(String id){reset();child=id;detail.setText("Reading saved policy…");paint();}
        void unavailable(){loaded=false;config=null;detail.setText("Cannot read policy. Check Firebase and connection.");paint();}
        void policy(DataSnapshot d){config=d;loaded=true;blocked=Boolean.TRUE.equals(d.child("paused").getValue(Boolean.class));boolean enabled=!Boolean.FALSE.equals(d.child("familyEnabled").getValue(Boolean.class));Long at=d.child("extraTime").child("at").getValue(Long.class),mins=d.child("extraTime").child("minutes").getValue(Long.class);boolean extra=at!=null&&mins!=null&&System.currentTimeMillis()<at+mins*60000L;detail.setText(blocked?(enabled?(extra?"Block saved • temporary extra time granted":"Block saved • child service must be online"):"Block saved • family controls paused"):"Manual block off • normal limits still apply");paint();}
        void catalog(DataSnapshot d){inventory=d;paint();}
        void usage(DataSnapshot d){report=d;paint();}
        int category(String key){return config==null?0:FamilyCategories.category(Boolean.TRUE.equals(config.child("apps").child(key).child("blocked").getValue(Boolean.class)),Boolean.TRUE.equals(config.child("alwaysAllow").child(key).getValue(Boolean.class)));}
        boolean freshReport(){if(report==null)return false;Long ts=report.child("updatedAt").getValue(Long.class);return ts!=null&&today(ts)&&Boolean.TRUE.equals(report.child("usageMeasured").getValue(Boolean.class));}
        long minutes(String key){if(!freshReport())return -1;Long m=report.child("apps").child(key).child("minutes").getValue(Long.class);return m==null?-1:m;}
        void paint(){
            painting=true;action.setEnabled(loaded&&!saving&&uidOk(child));edit.setEnabled(loaded&&!saving);autoBlock.setEnabled(loaded&&!saving);autoBlock.setChecked(config==null||!Boolean.FALSE.equals(config.child("blockAtLimit").getValue(Boolean.class)));action.setText(saving?"Saving…":blocked?"UNBLOCK":"BLOCK");GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{blocked?0xff145132:0xff76233a,0xff18141b});bg.setCornerRadius(dp(14));bg.setStroke(dp(1),blocked?0xff7dda9d:0xffdf737e);action.setBackground(bg);painting=false;
            Long limit=config==null?null:config.child("total").getValue(Long.class);limitText.setText(limit==null?"No limit saved":limit<0?"Unlimited access":duration(limit));
            ArrayList<ArrayList<DataSnapshot>> groups=new ArrayList<>();for(int i=0;i<3;i++)groups.add(new ArrayList<>());
            if(inventory!=null)for(DataSnapshot item:inventory.child("apps").getChildren())if(item.getKey()!=null&&Boolean.TRUE.equals(item.child("controllable").getValue(Boolean.class))&&item.child("name").exists())groups.get(category(item.getKey())).add(item);
            long[] total={0,0,0};boolean[] missing={false,false,false};LinearLayout[] containers={entertainmentRows,availableRows,blockedRows};
            for(int i=0;i<3;i++){ArrayList<DataSnapshot> group=groups.get(i);group.sort((x,y)->{int cmp=Long.compare(minutes(y.getKey()),minutes(x.getKey()));return cmp!=0?cmp:String.valueOf(x.child("name").getValue()).compareToIgnoreCase(String.valueOf(y.child("name").getValue()));});for(DataSnapshot item:group){long m=minutes(item.getKey());if(m<0)missing[i]=true;else total[i]+=m;}
                LinearLayout rows=containers[i];rows.removeAllViews();int count=Math.min(3,group.size());for(int j=0;j<count;j++)appRow(rows,group.get(j));final int filter=i+2;if(group.size()>count){TextView more=cardText(rows,(group.size()-count)+" more apps  ›",13,gold,true);more.setOnClickListener(v->openCategory(filter));}if(group.isEmpty())cardText(rows,inventory==null?"Waiting for app inventory":"No eligible apps in this category",12,0xffc8c3b8,false);
            }
            boolean known=inventory!=null&&freshReport()&&!missing[0];String used=known?"Today used: "+duration(total[0])+" (approx.)":"Today's usage unavailable";
            remaining.setText(used+(limit!=null&&limit>=0&&known?" • "+duration(Math.max(0,limit-total[0]))+" remaining":limit!=null&&limit<0?" • No limit for today":""));
            availableTime.setText(inventory!=null&&freshReport()&&!missing[1]?"Today used: "+duration(total[1])+" (approx.)":"Today's usage unavailable");blockedTime.setText(groups.get(2).size()+" apps • Individually blocked");
        }
        void appRow(LinearLayout rows,DataSnapshot item){
            String key=item.getKey(),name=item.child("name").getValue(String.class);LinearLayout row=new LinearLayout(MainActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(6),0,dp(6));ImageView icon=new ImageView(MainActivity.this);icon.setImageResource(R.drawable.japz_mark);String raw=item.child("icon").getValue(String.class);
            if(raw!=null&&raw.length()<=8192)try{byte[] bytes=android.util.Base64.decode(raw,android.util.Base64.DEFAULT);android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(o.outWidth>0&&o.outWidth<=64&&o.outHeight>0&&o.outHeight<=64){o.inJustDecodeBounds=false;android.graphics.Bitmap bm=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(bm!=null)icon.setImageBitmap(bm);}}catch(Exception ignored){}
            row.addView(icon,new LinearLayout.LayoutParams(dp(32),dp(32)));TextView n=graphicText(name,15,white,false);n.setPadding(dp(9),0,dp(4),0);n.setMaxLines(2);row.addView(n,new LinearLayout.LayoutParams(0,-2,1));long m=minutes(key);row.addView(graphicText(m<0?"—":duration(m),13,gold,false));rows.addView(row);row.setOnClickListener(v->{if(uidOk(child))appPolicyDialog(user,child,key,name,Boolean.TRUE.equals(item.child("system").getValue(Boolean.class)),()->{});});
        }
        void editLimit(){if(!loaded||!uidOk(child))return;DailyLimitPanel panel=new DailyLimitPanel(user);panel.bind(child);panel.showValue(config==null?null:config.child("total").getValue(Long.class));ScrollView scroll=new ScrollView(MainActivity.this);scroll.addView(panel);new AlertDialog.Builder(MainActivity.this).setTitle("Entertainment limit").setView(scroll).setNegativeButton("Close",null).show();}
        void toggle(){if(!loaded||saving||!uidOk(child))return;Map<String,Object> change=new HashMap<>();change.put("paused",!blocked);if(!blocked){change.put("familyEnabled",true);change.put("extraTime",null);}save(change);}
        void save(Map<String,Object> change){if(!loaded||saving||!uidOk(child))return;final String id=child;final int gen=generation;saving=true;paint();controls(user,id).updateChildren(change).addOnCompleteListener(task->{if(gen!=generation||!id.equals(child)||!active)return;saving=false;if(task.isSuccessful()){msg("Entertainment policy saved. Child controls must be active.");}else{detail.setText("Could not save policy. Check Firebase and connection.");error(task.getException());}paint();});}
    }
    void parent(FirebaseUser u){
        String[] titles={"Family dashboard","Usage history","Tasks & rewards","Family map","More","Device controls"};
        shell(titles[parentTab]);body.setPadding(dp(14),dp(14),dp(14),dp(16));nav(u);
        final Long[] mins={null},target={null},timestamp={null};final String[] selected={""};
        LinearLayout profile=panel(),profileRow=new LinearLayout(this);profileRow.setGravity(Gravity.CENTER_VERTICAL);TextView avatar=graphicText("?",27,gold,true);avatar.setGravity(Gravity.CENTER);GradientDrawable avatarBg=new GradientDrawable();avatarBg.setColor(0xff31291b);avatarBg.setShape(GradientDrawable.OVAL);avatarBg.setStroke(dp(2),gold);avatar.setBackground(avatarBg);profileRow.addView(avatar,new LinearLayout.LayoutParams(dp(56),dp(56)));LinearLayout profileWords=new LinearLayout(this);profileWords.setOrientation(1);profileWords.setPadding(dp(12),0,0,0);TextView familyName=cardText(profileWords,"Choose child  ›",20,white,true);TextView childInfo=cardText(profileWords,"Child device • not selected",12,0xffc8c3b8,false);profileRow.addView(profileWords,new LinearLayout.LayoutParams(0,-2,1));profile.addView(profileRow);
        final Ring[] ring={null};final TextView[] stamp={null},summary={null},metric={null};final ProgressBar[] usageBar={null};final DailyLimitPanel[] limits={null};final LinearLayout[] deviceBox={null};final DataSnapshot[] live={null};final TextView[] liveState={null},appName={null},appTime={null},dailyLimitText={null};final boolean[] connectedNow={false};final DashboardBlock[] blockCard={null};final DataSnapshot[] health={null};final TextView[] healthLabel={null},commandLabel={null};final Long[] requestedLock={null},requestedHome={null};
        Runnable paint=()->{
            boolean fresh=timestamp[0]!=null&&today(timestamp[0]);
            DataSnapshot l=live[0];Long ts=l==null?null:l.child("updatedAt").getValue(Long.class),sec=l==null?null:l.child("seconds").getValue(Long.class),session=l==null?null:l.child("sessionSeconds").getValue(Long.class);long age=ts==null?Long.MAX_VALUE:System.currentTimeMillis()-ts;boolean current=connectedNow[0]&&age>=-10000&&age<20000&&sec!=null;
            if(ring[0]!=null)ring[0].update(UsageDisplay.minutes(current,sec,mins[0]),null,current||fresh);
            if(liveState[0]!=null){liveState[0].setText(current?"● LIVE":"Not live");liveState[0].setTextColor(current?0xff77d7a0:0xffc8c3b8);}
            if(dailyLimitText[0]!=null)dailyLimitText[0].setText(target[0]==null?"Not set":target[0]<0?"Unlimited":duration(target[0]));
            if(appName[0]!=null){String n=current?l.child("appName").getValue(String.class):null;appName[0].setText(n==null?"No live app shared":n);appTime[0].setText(current&&n!=null&&session!=null?"Running for "+secondsLabel(session)+" • "+Math.max(0,age/1000)+"s ago":"Active-app sharing must be enabled on Kids 360.");}
            if(childInfo!=null&&uidOk(selected[0]))childInfo.setText(current?"● Live usage report":"Child device • linked");
            if(healthLabel[0]!=null){DataSnapshot h=health[0];Long ht=h==null?null:h.child("updatedAt").getValue(Long.class);boolean recent=connectedNow[0]&&ht!=null&&ControlReliability.fresh(System.currentTimeMillis(),ht,45000L);healthLabel[0].setText(!uidOk(selected[0])?"Choose a linked child":recent?(Boolean.TRUE.equals(h.child("policyEnabled").getValue(Boolean.class))?"● Control service reporting":"● Service reporting • policy paused"):"⚠ Control service not confirmed — check child permissions / internet");healthLabel[0].setTextColor(recent?0xff83d7a2:gold);if(commandLabel[0]!=null){StringBuilder text=new StringBuilder();for(String name:new String[]{"lock","home"}){Long requested=name.equals("lock")?requestedLock[0]:requestedHome[0];Long ack=h==null?null:h.child(name+"At").getValue(Long.class);String result=h==null?null:h.child(name+"Result").getValue(String.class);if(requested!=null){if(text.length()>0)text.append("\n");text.append(name.equals("lock")?"Lock: ":"Close/Home: ");text.append(ack!=null&&ack.equals(requested)&&result!=null?result:ControlReliability.fresh(System.currentTimeMillis(),requested,60000L)?"Waiting for child acknowledgement":"No acknowledgement / expired");}}commandLabel[0].setText(text.length()==0?"No recent remote command":text.toString());}}
            if(stamp[0]!=null)stamp[0].setText(timestamp[0]==null?"No shared report":"Last shared "+new java.text.SimpleDateFormat("dd MMM, HH:mm",Locale.getDefault()).format(new Date(timestamp[0]))+(fresh?"":" • earlier"));
            if(summary[0]!=null){if(target[0]==null)summary[0].setText("Daily goal not set");else if(mins[0]==null||!fresh)summary[0].setText("Goal: "+duration(target[0])+" • awaiting report");else{long left=target[0]-mins[0];summary[0].setText(left>0?duration(left)+" remaining":left==0?"Goal reached":duration(-left)+" over goal");}}
            if(metric[0]!=null)metric[0].setText(current?secondsLabel(sec):mins[0]==null?"—":duration(mins[0])+(fresh?"":" • earlier"));
            if(current&&summary[0]!=null&&target[0]!=null&&target[0]>=0)summary[0].setText(secondsLabel(Math.max(0,target[0]*60-sec))+" remaining");
            if(usageBar[0]!=null)usageBar[0].setProgress(fresh&&mins[0]!=null&&target[0]!=null&&target[0]>=0?(target[0]==0?100:(int)Math.min(100,100L*mins[0]/target[0])):0);
            if(summary[0]!=null&&target[0]!=null&&target[0]<0)summary[0].setText("Unlimited daily limit");
        };
        java.util.function.Consumer<String> connect=id->{
            if(!uidOk(id)){msg("Invalid child ID.");return;}
            clearWatch();health[0]=null;requestedLock[0]=null;requestedHome[0]=null;if(blockCard[0]!=null)blockCard[0].reset();live[0]=null;connectedNow[0]=false;selected[0]="";mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();msg("Checking family connection…");
            watch(db.child("links").child(id),link->{
                if(!u.getUid().equals(link.getValue(String.class))){health[0]=null;requestedLock[0]=null;requestedHome[0]=null;if(blockCard[0]!=null)blockCard[0].reset();live[0]=null;connectedNow[0]=false;selected[0]="";familyName.setText("Choose child  ▾");mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();msg("Child not linked.");return;}
                if(id.equals(selected[0]))return;
                selected[0]=id;rememberChild(u,id);familyName.setText(profiles(u).get(id)+"  ›");String display=profiles(u).get(id);avatar.setText(display==null||display.isEmpty()?"?":display.substring(0,1).toUpperCase(Locale.ROOT));childInfo.setText("Child device • linked");msg("Child linked");if(limits[0]!=null)limits[0].bind(id);if(deviceBox[0]!=null)renderDevicePanel(deviceBox[0],u,id);
                watch(db.child("controlHealth").child(id).child(u.getUid()),data->{if(id.equals(selected[0])){health[0]=data;paint.run();}},()->{if(id.equals(selected[0])){health[0]=null;paint.run();}});
                watch(controls(u,id),data->{if(id.equals(selected[0])){requestedLock[0]=data.child("lockAt").getValue(Long.class);requestedHome[0]=data.child("homeAt").getValue(Long.class);paint.run();}},()->{if(id.equals(selected[0])){requestedLock[0]=null;requestedHome[0]=null;paint.run();}});
                watch(db.child("status").child(id),data->{if(!id.equals(selected[0]))return;mins[0]=data.child("minutes").getValue(Long.class);timestamp[0]=data.child("updatedAt").getValue(Long.class);paint.run();},()->{if(id.equals(selected[0])){mins[0]=null;timestamp[0]=null;paint.run();}});
                watch(db.child("liveUsage").child(id).child(u.getUid()),data->{if(id.equals(selected[0])){live[0]=data;paint.run();}},()->{live[0]=null;paint.run();});
                watch(FirebaseDatabase.getInstance().getReference(".info/connected"),data->{connectedNow[0]=Boolean.TRUE.equals(data.getValue(Boolean.class));paint.run();},()->{connectedNow[0]=false;paint.run();});
                liveDashboardPulse=new Runnable(){public void run(){if(active&&id.equals(selected[0])){paint.run();handler.postDelayed(this,1000);}}};handler.post(liveDashboardPulse);
                if(blockCard[0]!=null){blockCard[0].bind(id);watch(controls(u,id),data->{if(id.equals(selected[0]))blockCard[0].policy(data);},()->{if(id.equals(selected[0]))blockCard[0].unavailable();});watch(db.child("installedApps").child(id).child(u.getUid()),data->{if(id.equals(selected[0]))blockCard[0].catalog(data);},()->{if(id.equals(selected[0]))blockCard[0].catalog(null);});watch(db.child("controlReports").child(id).child(u.getUid()),data->{if(id.equals(selected[0]))blockCard[0].usage(data);},()->{if(id.equals(selected[0]))blockCard[0].usage(null);});}
                watch(controls(u,id).child("total"),data->{if(id.equals(selected[0])){target[0]=data.getValue(Long.class);paint.run();if(limits[0]!=null)limits[0].showValue(target[0]);}},()->{if(id.equals(selected[0])){target[0]=null;paint.run();}});
            },()->{health[0]=null;requestedLock[0]=null;requestedHome[0]=null;if(blockCard[0]!=null)blockCard[0].reset();live[0]=null;connectedNow[0]=false;selected[0]="";familyName.setText("Choose child  ▾");mins[0]=null;target[0]=null;timestamp[0]=null;paint.run();msg("Link unavailable or removed");});
        };
        Runnable pairing=()->pairOptions(u,connect);
        profile.setOnClickListener(v->familyDialog(u,connect,pairing));familyName.setOnClickListener(v->familyDialog(u,connect,pairing));
        if(parentTab==0){
            LinearLayout connection=panel();cardText(connection,"Control engine",17,gold,true);healthLabel[0]=cardText(connection,"Waiting for child service",14,gold,true);commandLabel[0]=cardText(connection,"No recent remote command",12,white,false);cardText(connection,"An accepted Android action is not a guarantee that a screen remains locked. Missing heartbeat means control is not confirmed.",11,0xffc8c3b8,false);
            blockCard[0]=new DashboardBlock(u);body.addView(blockCard[0]);
            LinearLayout shortcuts=new LinearLayout(this);String[] captions={"Overview","Apps","Controls","Location"};Runnable[] actions={()->{},()->installedApps(u,selected[0]),()->{parentTab=5;render();},()->parentLocation(u,selected[0])};for(int i=0;i<captions.length;i++){final int k=i;Button t=appsAction(captions[i],i==0,actions[i]);t.setTextSize(10);t.setPadding(0,0,0,0);shortcuts.addView(t,new LinearLayout.LayoutParams(0,dp(42),1));}body.addView(shortcuts);
            LinearLayout p=panel(),heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);heading.addView(graphicText("Live screen time (today)",16,white,true),new LinearLayout.LayoutParams(0,-2,1));liveState[0]=graphicText("Not live",11,gold,true);heading.addView(liveState[0]);p.addView(heading);
            cardText(p,"Total eligible-app usage across all categories.",12,0xffc8c3b8,false);
            metric[0]=cardText(p,"—",20,white,true);stamp[0]=cardText(p,"Waiting for child report",11,0xffbbbbbb,false);
            LinearLayout current=panel();cardText(current,"Current active app",15,white,true);LinearLayout currentRow=new LinearLayout(this);currentRow.setGravity(Gravity.CENTER_VERTICAL);LinearLayout appWords=new LinearLayout(this);appWords.setOrientation(1);appName[0]=cardText(appWords,"No live app shared",17,white,true);appTime[0]=cardText(appWords,"Enable sharing on Kids 360.",11,gold,false);currentRow.addView(appWords,new LinearLayout.LayoutParams(0,-2,1));Button close=coloredAction("Close app",0xff541c2b,0xffdf737e,()->sendFamilyCommand(u,selected[0],"homeAt"));currentRow.addView(close,new LinearLayout.LayoutParams(dp(96),dp(52)));current.addView(currentRow);
            LinearLayout quick=new LinearLayout(this);String[] quickNames={"Lock now","Go home","Extra time"};int[] colors={0xff49256d,0xff62461c,0xff145132};int[] borders={0xffad7cff,gold,0xff7dda9d};Runnable[] quickActions={()->sendFamilyCommand(u,selected[0],"lockAt"),()->sendFamilyCommand(u,selected[0],"homeAt"),()->extraTimeDialog(u,selected[0])};for(int i=0;i<quickNames.length;i++){Button q=coloredAction(quickNames[i],colors[i],borders[i],quickActions[i]);q.setTextSize(11);q.setPadding(0,0,0,0);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(52),1);lp.setMargins(dp(2),0,dp(2),0);quick.addView(q,lp);}body.addView(quick);
            sectionCard("Temporary extra time","5, 10, 15 or 30 minutes of overall-limit relief.","Choose",()->extraTimeDialog(u,selected[0]));
            sectionCard("Installed apps","All reported apps, including eligible preinstalled apps.","Manage apps",()->installedApps(u,selected[0]));
            sectionCard("Live location","View an active location-sharing session.","Open map",()->parentLocation(u,selected[0]));
            sectionCard("App installation & removal","Review new apps and installed/removed activity.","Manage",()->appInstallManager(u,selected[0]));
            sectionCard("Child protection PIN","Manage protection for sensitive in-app settings.","Manage PIN",()->parentPin(u,selected[0]));
            sectionCard("Device controls","Brightness, media volume, screen lock and limits.","Open controls",()->{parentTab=5;render();});
            sectionCard("Control status","Last child service report.","View status",()->controlStatus(u,selected[0]));
            button("＋ Connect child",pairing);
        }else if(parentTab==5){
            deviceBox[0]=new LinearLayout(this);deviceBox[0].setOrientation(1);body.addView(deviceBox[0]);cardText(deviceBox[0],"Select a connected child to manage device controls.",15,white,false);
        }else if(parentTab==1){
            LinearLayout p=panel();cardText(p,"Latest screen-time report",14,gold,true);metric[0]=cardText(p,"No shared report",30,white,true);
            stamp[0]=cardText(p,"",13,0xffbbbbbb,false);
            button("Daily history • last 7 days",()->showHistory(u,selected[0]));
            button("Installed apps and usage",()->installedApps(u,selected[0]));
            label("Reports are shared explicitly by the child. Dates follow the child device's local day.",13,0xffaaaaaa);
        }else if(parentTab==2){
            sectionCard("Assigned task","Send one task or homework reminder and review the child's completion request.","Manage task",()->taskPanel(u,selected[0]));
            sectionCard("Rewards","Send a reward message or agreed extra time. No automatic access change.","Edit reward",()->planDialog(u,selected[0],"reward","Rewards","Reward or agreed bonus time"));
            sectionCard("Learning & activity","Create your own reading, maths, exercise or other activity task.","Assign activity",()->taskPanel(u,selected[0]));
        }else if(parentTab==3){
            sectionCard("Live location","View current location during an approved sharing session.","Open live location",()->parentLocation(u,selected[0]));
            sectionCard("Home / safe-zone label","Save an agreed home or school name. Geofence alerts are not implemented.","Edit place name",()->planDialog(u,selected[0],"safezone","Home / school","Place name only, no automatic arrival alerts"));
        }else{
            button("Tasks & rewards",()->{parentTab=2;render();});button("Family map",()->{parentTab=3;render();});button("Family management",()->familyDialog(u,connect,pairing));button("＋ Add child",pairing);
            button("Share parent pairing link",()->createParentLink(u,connect));
            button("Set / change child protection PIN",()->parentPin(u,selected[0]));
            button("My account",()->new AlertDialog.Builder(this).setTitle("My account").setMessage("Verified email: "+u.getEmail()+"\nVersion: "+BuildConfig.VERSION_NAME).setPositiveButton("Close",null).show());
            button("Share app",()->{Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,"JAPZ Family 360: https://github.com/japsharis/JAPZ-Family-360/releases");startActivity(Intent.createChooser(i,"Share JAPZ Family 360"));});
            button("Check for updates",()->checkForUpdate(true));button("Sign out",()->{auth.signOut();render();});
        }
        String saved=getPreferences(0).getString("child_"+u.getUid(),"");if(uidOk(saved))connect.accept(saved);
        if(!pendingCode.isEmpty())parentPairDialog(u,connect);else if(!waitingCode.isEmpty())watchParentInvite(u,waitingCode,connect);
        if(!parentToken.isEmpty())watchParentLink(u,connect);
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
        if(uidOk(parent))for(String key:new String[]{"sharedApps","dailyHistory","taskFlow","controls","controlReports","installedApps","parentPins","liveLocations","appChanges","liveUsage","controlHealth"})changes.put(key+"/"+id+"/"+parent,null);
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
        if(liveLocationDialog!=null)liveLocationDialog.dismiss();
        LinearLayout layout=appsSurface();appsHeader(layout,"Live location","Shared by the linked child");
        LiveMapView frame=new LiveMapView(this);
        frame.setContentDescription("Live OpenStreetMap position");layout.addView(frame,new LinearLayout.LayoutParams(-1,dp(235)));
        LinearLayout mapTools=new LinearLayout(this);mapTools.setGravity(Gravity.CENTER);
        mapTools.addView(appsAction("−",false,()->frame.zoom(-1)),new LinearLayout.LayoutParams(0,dp(40),1));mapTools.addView(appsAction("+",false,()->frame.zoom(1)),new LinearLayout.LayoutParams(0,dp(40),1));layout.addView(mapTools);
        TextView credit=graphicText("© OpenStreetMap contributors",11,gold,false);credit.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://www.openstreetmap.org/copyright")));}catch(Exception ignored){}});layout.addView(credit);
        Button enableMap=appsAction("Load map • OpenStreetMap",true,()->new AlertDialog.Builder(this).setTitle("Load map tiles?").setMessage("OpenStreetMap receives requests for tiles around the shared location, which can reveal its approximate area. Continue only with your family's agreement.").setNegativeButton("Cancel",null).setPositiveButton("Load map",(d,i)->frame.enable()).show());layout.addView(enableMap,new LinearLayout.LayoutParams(-1,dp(42)));
        LinearLayout stateCard=nestedCard(layout);TextView state=cardText(stateCard,"Connecting…",20,gold,true);
        TextView details=cardText(stateCard,"Waiting for an approved sharing session.",14,white,false);
        TextView coordinates=cardText(stateCard,"",13,0xffc8c3b8,false);
        final DataSnapshot[] latest={null};final boolean[] online={false};
        final Button[] map={null};final Dialog[] dialog={null};Handler ui=new Handler(Looper.getMainLooper());
        Runnable paint=()->{
            if(dialog[0]==null||!dialog[0].isShowing())return;
            DataSnapshot d=latest[0];Long ts=d==null?null:d.child("updatedAt").getValue(Long.class),until=d==null?null:d.child("expiresAt").getValue(Long.class),fix=d==null?null:d.child("fixAt").getValue(Long.class);
            Double lat=d==null?null:d.child("lat").getValue(Double.class),lon=d==null?null:d.child("lon").getValue(Double.class),acc=d==null?null:d.child("accuracy").getValue(Double.class);
            long now=System.currentTimeMillis();boolean current=online[0]&&until!=null&&until>now&&ts!=null&&fix!=null&&now-ts<90000L&&now-fix<120000L&&lat!=null&&lon!=null;
            state.setText(current?"● Live sharing":!online[0]?"Offline":until!=null&&until>now?"Waiting for fresh GPS":"Not sharing");
            state.setTextColor(current?0xff87d6a4:gold);map[0].setEnabled(current);
            details.setText(current?"Updated "+Math.max(0,(now-ts)/1000)+" seconds ago\nAccuracy: approximately "+(acc==null?"unknown":Math.round(acc)+" m")+"\nSession ends at "+new java.text.SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(until)):"Ask the child to start a live location session in Kids 360. Old or offline positions are not displayed as live.");
            coordinates.setText(current?String.format(Locale.US,"%.5f, %.5f",lat,lon):"");if(current)frame.position(lat,lon,acc==null?0:acc);else frame.clearPosition();
        };
        map[0]=appsAction("Open current position in Maps",true,()->{DataSnapshot d=latest[0];if(d==null||!map[0].isEnabled())return;Long t=d.child("updatedAt").getValue(Long.class),e=d.child("expiresAt").getValue(Long.class);if(!online[0]||t==null||e==null||System.currentTimeMillis()-t>=90000||System.currentTimeMillis()>=e){paint.run();return;}Double lat=d.child("lat").getValue(Double.class),lon=d.child("lon").getValue(Double.class);if(lat==null||lon==null)return;try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("geo:"+lat+","+lon+"?q="+lat+","+lon)));}catch(Exception ex){msg("No compatible map app installed.");}});
        map[0].setEnabled(false);layout.addView(map[0],new LinearLayout.LayoutParams(-1,dp(46)));
        cardText(layout,"Map marker updates during an active session. External Maps remains optional.",12,0xffc8c3b8,false);
        Button close=appsAction("Close",false,()->dialog[0].dismiss());layout.addView(close,new LinearLayout.LayoutParams(-1,dp(44)));
        DatabaseReference ref=db.child("liveLocations").child(id).child(u.getUid()),connection=FirebaseDatabase.getInstance().getReference(".info/connected");
        ValueEventListener listener=new ValueEventListener(){public void onDataChange(DataSnapshot d){latest[0]=d;paint.run();}public void onCancelled(DatabaseError e){latest[0]=null;paint.run();}};
        ValueEventListener connectivity=new ValueEventListener(){public void onDataChange(DataSnapshot d){online[0]=Boolean.TRUE.equals(d.getValue(Boolean.class));paint.run();}public void onCancelled(DatabaseError e){online[0]=false;paint.run();}};
        Runnable pulse=new Runnable(){public void run(){if(dialog[0]!=null&&dialog[0].isShowing()){paint.run();ui.postDelayed(this,1000);}}};
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);LinearLayout wrapper=appsSurface();layout.setBackgroundColor(android.graphics.Color.TRANSPARENT);scroll.addView(layout);wrapper.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));dialog[0]=appsDialog(wrapper,true);liveLocationDialog=dialog[0];dialog[0].setOnDismissListener(d->{frame.close();ref.removeEventListener(listener);connection.removeEventListener(connectivity);ui.removeCallbacks(pulse);if(liveLocationDialog==dialog[0])liveLocationDialog=null;});
        ref.addValueEventListener(listener);connection.addValueEventListener(connectivity);ui.post(pulse);
    }
    Intent liveLocationIntent(){return new Intent().setClassName(this,"com.japz.family360.LiveLocationService");}
    void locationSharingCard(){
        sectionCard("Live location sharing","Share your current location with your linked parent for one hour. You can stop at any time.","Start sharing",()->requestLiveShare());
        button("Stop location sharing",()->{stopLiveShare();msg("Location sharing stopped.");});
    }
    void requestLiveShare(){
        if(BuildConfig.IS_PARENT||!uidOk(childParent)){msg("Pair first.");return;}
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){msg("Enable notifications first to keep sharing visible.");return;}
        String p=childParent;
        new AlertDialog.Builder(this).setTitle("Share live location for 1 hour?").setMessage("Your linked parent will receive your latest GPS location while sharing is active, including when you leave the app. If the parent loads the embedded map, OpenStreetMap receives map tile requests around your location. An ongoing notification shows that location is being shared. You can stop at any time. No location history is saved.").setNegativeButton("Cancel",null).setPositiveButton("Start sharing",(d,i)->{
            liveShareParent=p;
            if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,android.Manifest.permission.ACCESS_FINE_LOCATION},74);else beginLiveShare();
        }).show();
    }
    void beginLiveShare(){
        if(BuildConfig.IS_PARENT||!active||!uidOk(liveShareParent)||!liveShareParent.equals(childParent)){msg("Open Kids 360 and start sharing again.");return;}
        try{startForegroundService(liveLocationIntent().putExtra("parent",liveShareParent));msg("Location sharing requested. Check the ongoing notification.");}catch(Exception e){msg("Cannot start location sharing. Check Android permissions.");}
    }
    void stopLiveShare(){if(!BuildConfig.IS_PARENT){liveShareParent="";getSharedPreferences("live_location_status",0).edit().clear().apply();stopService(liveLocationIntent());}}
    void stopInviteWatch(){if(inviteRef!=null&&inviteListener!=null)inviteRef.removeEventListener(inviteListener);inviteRef=null;inviteListener=null;}
    void parentPairDialog(FirebaseUser u,java.util.function.Consumer<String> connect){
        EditText e=dialogField("6-digit invitation code",true);e.setText(pendingCode);pendingCode="";
        new AlertDialog.Builder(this).setTitle("Connect child").setMessage("Open Kids 360 on the child's device and generate a code. Enter it here or open the invitation link. The child must confirm your verified email.").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Connect",(d,i)->{
            String code=val(e);if(!code.matches("[0-9]{6}")){msg("Enter a 6-digit code.");return;}
            Map<String,Object> request=new HashMap<>();request.put("parent",u.getUid());request.put("email",u.getEmail());
            db.child("pairCodes").child(code).child("request").setValue(request).addOnSuccessListener(x->{waitingCode=code;msg("Code accepted. Confirm the family connection on the child phone.");watchParentInvite(u,code,connect);}).addOnFailureListener(x->{msg("Code expired, unavailable, or already requested. Generate a new code.");});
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
                new AlertDialog.Builder(MainActivity.this).setTitle("Confirm your parent").setMessage("Verified parent account: "+email+"\nOnly approve if this is your parent. Linking connects the family. Device controls require separate permission setup.").setNegativeButton("Reject",(d,i)->{db.child("pairCodes").child(code).removeValue();childCode="";display.setText("Invitation rejected");}).setPositiveButton("Approve",(d,i)->{
                    if(System.currentTimeMillis()>=childCodeExpiry){msg("Invitation expired.");return;}
                    if(uidOk(childParent)){msg("Unlink the existing parent in Settings first.");return;}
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
    @Override public void onRequestPermissionsResult(int req,String[] perms,int[] results){super.onRequestPermissionsResult(req,perms,results);if(req==72&&active){render();return;}if(req==74&&active){if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED)beginLiveShare();else msg("Location permission not granted.");return;}if(req==41&&active){if(checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED)sendLocation();else msg("Location permission not granted.");}}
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
        shell("Welcome to Kids 360");
        label("Set up with your parent. The app can limit selected nonessential apps, report screen time and apply device controls only after permissions are enabled. Calls, emergency access, Android Settings and the ability to stop controls remain available.",15,white);
        button("Continue",()->{busy=true;auth.signInAnonymously().addOnSuccessListener(x->render()).addOnFailureListener(this::error);});
    }
    void resetSettingsPin(){settingsVerifiedParent="";settingsPinEpoch++;}
    void settingsPinScreen(FirebaseUser u){
        final String p=childParent;final int epoch=settingsPinEpoch;
        LinearLayout gate=panel();gate.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView hero=new ImageView(this);hero.setImageResource(R.drawable.limit_hero);hero.setContentDescription("Parent settings lock");gate.addView(hero,new LinearLayout.LayoutParams(-1,dp(120)));
        TextView heading=cardText(gate,"Parent verification",24,gold,true);heading.setGravity(Gravity.CENTER);
        cardText(gate,"Enter your 6-digit parent PIN to open protected settings.",14,white,false).setGravity(Gravity.CENTER);
        EditText pin=dialogField("6-digit parent PIN",true);pin.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);pin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});pin.setSingleLine(true);pin.setGravity(Gravity.CENTER);pin.setTextSize(22);pin.setBackground(premiumCard());gate.addView(pin,new LinearLayout.LayoutParams(-1,dp(58)));
        TextView feedback=cardText(gate,"Your parent sets this PIN in Family 360.",12,0xffc8c3b8,false);
        final boolean[] pending={false};final Button[] confirm={null};
        Runnable verify=()->{
            if(pending[0]||!settingsGateCurrent(gate,p,epoch))return;
            String value=pin.getText().toString();if(!value.matches("[0-9]{6}")){feedback.setText("Enter exactly six digits.");return;}
            pin.setText("");pending[0]=true;confirm[0].setEnabled(false);feedback.setText("Checking parent PIN…");
            db.child("parentPins").child(u.getUid()).child(p).get().addOnSuccessListener(data->{
                if(!settingsGateCurrent(gate,p,epoch))return;
                if(!data.exists()){pending[0]=false;confirm[0].setEnabled(true);feedback.setText("No parent PIN configured. Set one in Family 360 first.");return;}
                String salt=data.child("salt").getValue(String.class),hash=data.child("hash").getValue(String.class);
                new Thread(()->{
                    boolean ok=PinStore.verify(MainActivity.this,value,salt,hash,p);
                    runOnUiThread(()->{
                        if(!settingsGateCurrent(gate,p,epoch))return;pending[0]=false;confirm[0].setEnabled(true);
                        if(ok){settingsVerifiedParent=p;android.view.inputmethod.InputMethodManager im=getSystemService(android.view.inputmethod.InputMethodManager.class);if(im!=null)im.hideSoftInputFromWindow(pin.getWindowToken(),0);render();}
                        else feedback.setText("Incorrect PIN or temporary retry limit. Try again.");
                    });
                },"settings-pin-verify").start();
            }).addOnFailureListener(e->{if(!settingsGateCurrent(gate,p,epoch))return;pending[0]=false;confirm[0].setEnabled(true);feedback.setText("Cannot verify PIN. Check internet and Firebase permissions.");});
        };
        confirm[0]=graphicButton("VERIFY PIN",verify);gate.addView(confirm[0],new LinearLayout.LayoutParams(-1,dp(48)));
        pin.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);pin.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE){verify.run();return true;}return false;});
        Button home=appsAction("Continue to Home",false,()->{resetSettingsPin();childTab=0;render();});gate.addView(home,new LinearLayout.LayoutParams(-1,dp(44)));
        Button tasks=appsAction("My tasks",false,()->{resetSettingsPin();childTab=2;render();});gate.addView(tasks,new LinearLayout.LayoutParams(-1,dp(44)));
        Button safety=appsAction("Safety & privacy",false,()->safetyDialog(u));gate.addView(safety,new LinearLayout.LayoutParams(-1,dp(44)));
        cardText(gate,"No PIN is needed for Home, tasks, safety controls or Android settings.",12,0xffc8c3b8,false).setGravity(Gravity.CENTER);
    }
    boolean settingsGateCurrent(View gate,String p,int epoch){return active&&childTab==1&&epoch==settingsPinEpoch&&p.equals(childParent)&&gate.isAttachedToWindow();}
    void childNavigation(){
        LinearLayout nav=new LinearLayout(this);nav.setBackgroundColor(0xff202020);root.addView(nav,new LinearLayout.LayoutParams(-1,dp(62)));
        String[] tabs={"⌂  Home","✓  Tasks","⚙  Settings"};
        int[] tabIds={0,2,1};
        for(int i=0;i<tabs.length;i++){final int n=tabIds[i];TextView t=new TextView(this);t.setText(tabs[i]);t.setTextSize(14);t.setGravity(Gravity.CENTER);t.setTextColor(n==childTab?gold:white);nav.addView(t,new LinearLayout.LayoutParams(0,-1,1));t.setOnClickListener(v->{if(childTab!=n)resetSettingsPin();childTab=n;render();});}
    }
    void child(FirebaseUser u){
        shell(childTab==0?"Home":childTab==2?"My tasks":"Settings");body.setPadding(dp(18),dp(24),dp(18),dp(24));
        childNavigation();String id=u.getUid();childParent="";
        TextView connected=label("Checking family connection…",14,gold);final int header=body.getChildCount();
        final String[] shown={null};
        watch(db.child("links").child(id),data->{
            String p=data.getValue(String.class);childParent=p==null?"":p;connected.setText(uidOk(childParent)?"Family connected":"Not paired");
            if(!childParent.equals(shown[0])){if(!settingsVerifiedParent.equals(childParent))resetSettingsPin();shown[0]=childParent;while(body.getChildCount()>header)body.removeViewAt(header);childContent(u);}
            if(!pendingParentToken.isEmpty()&&!uidOk(childParent)){String token=pendingParentToken;pendingParentToken="";acceptParentLink(u,token);}
        },()->{resetSettingsPin();childParent="";connected.setText("Connection unavailable");while(body.getChildCount()>header)body.removeViewAt(header);button("Retry connection",()->render());button("Back to phone Home",()->moveTaskToBack(true));});
    }
    void childContent(FirebaseUser u){
        String id=u.getUid();if(setupComplete())getSharedPreferences("family_setup",0).edit().putBoolean("ever_"+childParent,true).apply();
        if(!uidOk(childParent)){
            label("Connect with your parent to get started.",16,white);
            TextView invite=label("Pairing code",16,gold);
            button("Generate 6-digit code",()->createChildInvite(u,invite));
            if(!childCode.isEmpty()&&u.getUid().equals(childCodeOwner)&&System.currentTimeMillis()<childCodeExpiry)showChildInvite(u,invite);
            button("Paste invitation link",()->{EditText e=dialogField("Paste link from your parent",false);new AlertDialog.Builder(this).setTitle("Join family").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,i)->{String v=val(e);String token=null;try{token=v.matches("[a-f0-9]{32}")?v:android.net.Uri.parse(v).getQueryParameter("token");}catch(Exception ignored){}if(token==null||!token.matches("[a-f0-9]{32}")){msg("Invalid invitation link.");return;}acceptParentLink(u,token);}).show();});
            button("Check for updates",()->checkForUpdate(true));return;
        }
        if(!setupDeferred&&!setupComplete()&&((!getSharedPreferences("family_setup",0).contains("ever_"+childParent)&&!getSharedPreferences("family_setup",0).contains("complete"))||setupAuthorized)){setupWizard();return;}
        if(childTab==0){
            childLimitCard(u);
            controlHealthCard(u);
            LinearLayout hero=panel();cardText(hero,"Family connected",22,gold,true);cardText(hero,"Your family plan, daily limits and sharing status.",13,white,false);
            Button home=graphicButton("⌂   Back to phone Home",()->moveTaskToBack(true));hero.addView(home,new LinearLayout.LayoutParams(-1,dp(46)));
            sharingStatusCard(u);
            sectionCard("My tasks","View activities and family rewards.","Open tasks",()->{childTab=2;render();});
        }else if(childTab==2){
            sectionCard("My tasks","View activities assigned by your parent and send completion for review.","Open tasks",()->childTask(id));
            sectionCard("My family plan","View family schedules and rewards.","Open plan",()->childPlan(id));
            sectionCard("App removal requests","Review requests from your parent.","View requests",()->childRemovalRequests(u));
            button("Back to app Home",()->{resetSettingsPin();childTab=0;render();});
        }else{
            if(!childParent.equals(settingsVerifiedParent)){settingsPinScreen(u);return;}
            controlHealthCard(u);
            sharingStatusCard(u);
            LinearLayout setupCard=panel();ImageView hero=new ImageView(this);hero.setImageResource(R.drawable.control_hero);setupCard.addView(hero,new LinearLayout.LayoutParams(-1,dp(100)));cardText(setupCard,"PERMISSION SETUP",11,gold,true);cardText(setupCard,setupComplete()?"Setup complete":"Continue setup",21,white,true);cardText(setupCard,"Device access   •   Usage access   •   Complete",12,0xffc8c3b8,false);Button review=graphicButton("Review permissions  ›",()->withParentPin(u,()->{setupAuthorized=true;getSharedPreferences("family_setup",0).edit().remove("complete").apply();setupDeferred=false;render();}));setupCard.addView(review,new LinearLayout.LayoutParams(-1,dp(44)));
            sectionCard("Parent control settings","Parent PIN required for routine permission changes.","Manage settings",()->withParentPin(u,()->new AlertDialog.Builder(this).setTitle("Family controls").setItems(new String[]{"Review permissions","Stop family controls"},(d,i)->{if(i==0){setupAuthorized=true;getSharedPreferences("family_setup",0).edit().remove("complete").apply();setupDeferred=false;render();}else stopChildControls(u);}).show()));
            sectionCard("Safety & privacy","Stop sharing or controls at any time. No PIN needed.","Open safety controls",()->safetyDialog(u));
            button("Back to app Home",()->{resetSettingsPin();childTab=0;render();});
            sectionCard("Unlink device","Parent PIN required when configured.","Unlink",()->withParentPin(u,()->unlinkChild(u)));
            button("Check for updates",()->checkForUpdate(true));
            label("Parent PIN protects routine settings. Safety & privacy and Android settings remain available without a PIN.",12,0xffc8c3b8);
        }
    }
    boolean hasUsageAccess(){try{return getSystemService(AppOpsManager.class).checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())==AppOpsManager.MODE_ALLOWED;}catch(Exception e){return false;}}
    boolean accessibilityConfigured(){
        try{String enabled=Settings.Secure.getString(getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if(enabled!=null)for(String entry:enabled.split(":")){ComponentName cn=ComponentName.unflattenFromString(entry);if(cn!=null&&getPackageName().equals(cn.getPackageName())&&"com.japz.family360.FamilyControlService".equals(cn.getClassName()))return true;}
        }catch(Exception ignored){}return false;
    }
    boolean hasAccessibility(){
        try{android.view.accessibility.AccessibilityManager mgr=getSystemService(android.view.accessibility.AccessibilityManager.class);if(mgr==null)return false;
            for(android.accessibilityservice.AccessibilityServiceInfo info:mgr.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)){
                android.content.pm.ResolveInfo ri=info.getResolveInfo();android.content.pm.ServiceInfo si=ri==null?null:ri.serviceInfo;if(si!=null&&getPackageName().equals(si.packageName)&&si.name.endsWith(".FamilyControlService"))return true;
            }
        }catch(Exception ignored){}return false;
    }
    boolean setupComplete(){
        android.content.SharedPreferences p=getSharedPreferences("family_control",0);
        return uidOk(childParent)&&childParent.equals(getSharedPreferences("family_setup",0).getString("complete",""))&&childParent.equals(p.getString("parent",""))&&hasUsageAccess()&&hasAccessibility()&&getSystemService(NotificationManager.class).areNotificationsEnabled();
    }
    void setupWizard(){
        android.content.SharedPreferences p=getSharedPreferences("family_control",0);
        LinearLayout heroCard=panel();ImageView hero=new ImageView(this);hero.setImageResource(R.drawable.control_hero);heroCard.addView(hero,new LinearLayout.LayoutParams(-1,dp(110)));cardText(heroCard,"SETUP WIZARD",11,gold,true);cardText(heroCard,"Permission setup",23,white,true);cardText(heroCard,"Device access  •  Usage access  •  Complete",13,0xffc8c3b8,false);
        if(!childParent.equals(p.getString("inventory_parent",""))){
            label("Step 1 of 5 • Family permissions",15,gold);
            label("With your parent, review the setup. Your linked parent can see installed app names and icons, eligible app usage, and apply limits. No messages or screen contents are read. Settings, calls and emergency access remain available. You can stop controls.",15,white);
            button("Agree and continue",()->{p.edit().putString("inventory_parent",childParent).apply();render();});
        }else if(!getSystemService(NotificationManager.class).areNotificationsEnabled()||(getSystemService(NotificationManager.class).getNotificationChannel("family_control")!=null&&getSystemService(NotificationManager.class).getNotificationChannel("family_control").getImportance()==NotificationManager.IMPORTANCE_NONE)){
            label("Step 2 of 5 • Notifications",16,gold);label("Keep the Family Controls notification visible.",15,white);
            button("Enable notifications",()->{if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},72);else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));});
        }else if(!hasUsageAccess()){
            label("Step 3 of 5 • Usage access",16,gold);label("Allow Kids 360 to measure app usage and daily limits.",15,white);
            button("Open usage access",()->startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        }else if(!hasAccessibility()||!childParent.equals(p.getString("parent",""))){
            label("Step 4 of 5 • Family controls",16,gold);label("Enable the visible JAPZ Family Controls service. It uses app package names, not screen content.",15,white);
            button("Enable family controls",()->{p.edit().putString("parent",childParent).apply();if(hasAccessibility())render();else enableControls();});
        }else {
            label("Step 5 of 5 • Optional controls",16,gold);
            label("Brightness and per-app internet filtering require additional Android approval. You may skip either option.",15,white);
            if(!Settings.System.canWrite(this))button("Allow brightness control",()->startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))));
            if(!childParent.equals(p.getString("vpn_parent",""))||android.net.VpnService.prepare(this)!=null)button("Enable app internet filter",()->enableFirewall());
            button("Finish setup",()->{FirebaseUser u=auth.getCurrentUser();if(u==null||!u.isAnonymous()||!uidOk(childParent))return;getSharedPreferences("family_setup",0).edit().putString("complete",childParent).putBoolean("ever_"+childParent,true).apply();setupAuthorized=false;setupDeferred=false;childTab=0;render();sharingSetup(u);});
        }
        button("Set up later",()->{setupAuthorized=false;setupDeferred=true;render();});
    }
    void enableFirewall(){
        if(BuildConfig.IS_PARENT||!uidOk(childParent)){msg("Pair first.");return;}
        new AlertDialog.Builder(this).setTitle("Enable local internet filter?").setMessage("Android will ask for VPN permission. Only selected eligible apps are routed into this local filter; their network packets are discarded, not read for content, saved or sent to a server. Other apps retain normal access. Only one VPN can run at a time. Keep notifications enabled. You may stop the filter from Settings.").setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,i)->{
            Intent consent=android.net.VpnService.prepare(this);
            getSharedPreferences("family_control",0).edit().putString("vpn_parent",childParent).apply();
            if(consent!=null)startActivityForResult(consent,73);else startFirewall();
        }).show();
    }
    Intent firewallIntent(){return new Intent().setClassName(this,"com.japz.family360.FamilyFirewallService");}
    void startFirewall(){
        if(BuildConfig.IS_PARENT||!getSharedPreferences("family_control",0).getString("vpn_parent","").matches("[A-Za-z0-9_-]{20,128}"))return;
        try{startForegroundService(firewallIntent());msg("Internet filter starting. Check the visible notification.");}catch(Exception e){msg("Cannot start VPN. Check Android VPN and notification permissions.");}
    }
    void stopFirewall(){getSharedPreferences("family_control",0).edit().remove("vpn_parent").apply();if(!BuildConfig.IS_PARENT)stopService(firewallIntent());msg("Internet filter stopped.");}
    void enableControls(){
        if(!uidOk(childParent)){msg("Pair first.");return;}
        new AlertDialog.Builder(this).setTitle("Enable Family Controls?").setMessage("With your parent present, enable the visible Family Controls accessibility service. It uses foreground app package names and usage totals to apply agreed time limits and send reports. It does not read messages, passwords or screen contents. Device locking is one-time, and system settings and emergency calls stay accessible. You can stop the service in Android Settings.").setNegativeButton("Cancel",null).setPositiveButton("Enable",(d,i)->{
            getSharedPreferences("family_control",0).edit().putString("parent",childParent).apply();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }).show();
    }
    void parentPin(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        EditText e=dialogField("New 6-digit PIN",true);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle("Set / change child protection PIN").setNeutralButton("Remove PIN",(d,i)->new AlertDialog.Builder(this).setTitle("Remove PIN?").setMessage("Permission review and unlinking will no longer require a parent PIN.").setNegativeButton("Cancel",null).setPositiveButton("Remove",(q,k)->db.child("parentPins").child(id).child(u.getUid()).removeValue().addOnSuccessListener(x->msg("PIN removed.")).addOnFailureListener(this::error)).show()).setMessage("Choose a private six-digit PIN for permission review and unlinking. You can change it here. Stopping controls and Android settings remain available.").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{
            String value=val(e);if(!value.matches("[0-9]{6}")){msg("Enter exactly six digits.");return;}
            new Thread(()->{try{Map<String,Object> verifier=PinStore.create(value);db.child("parentPins").child(id).child(u.getUid()).setValue(verifier).addOnSuccessListener(x->msg("Child protection PIN saved.")).addOnFailureListener(this::error);}catch(Exception ex){runOnUiThread(()->msg("Could not save PIN."));}},"pin-create").start();
        }).show();
    }
    void withParentPin(FirebaseUser u,Runnable next){
        if(!uidOk(childParent)){msg("No linked parent.");return;}String p=childParent;
        db.child("parentPins").child(u.getUid()).child(p).get().addOnSuccessListener(data->{
            if(!active||!p.equals(childParent))return;
            if(!data.exists()){new AlertDialog.Builder(this).setTitle("No parent PIN configured").setMessage("Your parent can set a protection PIN from Family 360. Continue without a PIN?").setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,i)->next.run()).show();return;}
            String salt=data.child("salt").getValue(String.class),hash=data.child("hash").getValue(String.class);
            EditText e=dialogField("Parent PIN",true);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            new AlertDialog.Builder(this).setTitle("Parent verification").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Confirm",(d,i)->{
                String value=val(e);
                new Thread(()->{boolean ok=PinStore.verify(this,value,salt,hash,p);runOnUiThread(()->{if(!active||!p.equals(childParent))return;if(ok)next.run();else msg("Incorrect PIN or temporary retry limit.");});},"pin-verify").start();
            }).show();
        }).addOnFailureListener(x->msg("Cannot verify PIN. You can still stop controls from Settings."));
    }
    void unlinkChild(FirebaseUser u){
        if(!uidOk(childParent)){msg("No linked parent.");return;}
        String p=childParent,id=u.getUid();
        new AlertDialog.Builder(this).setTitle("Disconnect family?").setMessage("Stop controls and erase shared family data.").setNegativeButton("Cancel",null).setPositiveButton("Disconnect",(d,i)->{
            getSharedPreferences("family_control",0).edit().remove("parent").remove("vpn_parent").remove("inventory_parent").remove("live_usage_parent").remove("offline_parent").apply();getSharedPreferences("family_setup",0).edit().clear().apply();setupDeferred=false;stopService(firewallIntent());stopLiveShare();Map<String,Object> m=new HashMap<>();m.put("links/"+id,null);m.put("status/"+id,null);m.put("goals/"+id,null);m.put("familyPlans/"+id+"/"+p,null);m.put("familyLocations/"+id+"/"+p,null);clearExtras(m,id,p);
            db.updateChildren(m).addOnSuccessListener(x->{childParent="";render();msg("Family disconnected.");}).addOnFailureListener(this::error);
        }).show();
    }
    void pairOptions(FirebaseUser u,java.util.function.Consumer<String> connect){
        new AlertDialog.Builder(this).setTitle("Connect child").setItems(new String[]{"Share invitation link to child","Enter code from child app"},(d,i)->{if(i==0)createParentLink(u,connect);else parentPairDialog(u,connect);}).show();
    }
    void stopParentLinkWatch(){if(parentInviteRef!=null&&parentInviteListener!=null)parentInviteRef.removeEventListener(parentInviteListener);parentInviteRef=null;parentInviteListener=null;}
    void createParentLink(FirebaseUser u,java.util.function.Consumer<String> connect){
        byte[] bytes=new byte[16];new java.security.SecureRandom().nextBytes(bytes);StringBuilder sb=new StringBuilder();for(byte b:bytes)sb.append(String.format(Locale.US,"%02x",b&255));String token=sb.toString();
        Map<String,Object> v=new HashMap<>();v.put("parent",u.getUid());v.put("email",u.getEmail());v.put("expiresAt",System.currentTimeMillis()+600000L);
        db.child("parentInvites").child(token).setValue(v).addOnSuccessListener(x->{parentToken=token;watchParentLink(u,connect);String url="japzfamily://join?token="+token;Intent share=new Intent(Intent.ACTION_SEND);share.setType("text/plain");share.putExtra(Intent.EXTRA_TEXT,"JAPZ Kids 360 family invitation. Open this link in the child app, or copy it into Settings > Paste invitation link. Valid for 10 minutes: "+url);startActivity(Intent.createChooser(share,"Share parent invitation"));}).addOnFailureListener(this::error);
    }
    void watchParentLink(FirebaseUser u,java.util.function.Consumer<String> connect){
        stopParentLinkWatch();parentInviteRef=db.child("parentInvites").child(parentToken);
        parentInviteListener=new ValueEventListener(){public void onDataChange(DataSnapshot data){if(!active||parentInviteListener!=this)return;String child=data.child("child").getValue(String.class);if(child!=null&&uidOk(child)){parentToken="";stopParentLinkWatch();connect.accept(child);}}public void onCancelled(DatabaseError e){if(parentInviteListener==this)stopParentLinkWatch();}};
        parentInviteRef.addValueEventListener(parentInviteListener);
    }
    void acceptParentLink(FirebaseUser u,String token){
        if(uidOk(childParent)){msg("Already paired. Unlink in Settings first.");return;}
        DatabaseReference ref=db.child("parentInvites").child(token);
        ref.get().addOnSuccessListener(data->{if(!active)return;String parent=data.child("parent").getValue(String.class),email=data.child("email").getValue(String.class);Long expires=data.child("expiresAt").getValue(Long.class);
            if(parent==null||!uidOk(parent)||email==null||expires==null||expires<System.currentTimeMillis()||data.child("child").exists()){msg("Invitation expired or unavailable.");return;}
            new AlertDialog.Builder(this).setTitle("Join family").setMessage("Parent: "+email+"\nConfirm this is your parent. Family controls require separate permission setup.").setNegativeButton("Cancel",null).setPositiveButton("Pair",(d,i)->{
                Map<String,Object> changes=new HashMap<>();changes.put("links/"+u.getUid(),parent);changes.put("status/"+u.getUid(),null);changes.put("goals/"+u.getUid(),null);changes.put("parentInvites/"+token+"/child",u.getUid());
                db.updateChildren(changes).addOnSuccessListener(x->{childTab=1;render();msg("Paired successfully. Set up family controls.");}).addOnFailureListener(this::error);
            }).show();
        }).addOnFailureListener(this::error);
    }
    DatabaseReference controls(FirebaseUser u,String id){return db.child("controls").child(id).child(u.getUid());}
    class DailyLimitPanel extends LinearLayout {
        FirebaseUser user;String id="";int selected=-1;boolean touched=false,custom=false;
        TextView current;Spinner hours,minutes;ArrayList<Button> chips=new ArrayList<>();int[] values={5,10,15,30,45,60,90,120,180,240,360,-1};
        DailyLimitPanel(FirebaseUser u){super(MainActivity.this);user=u;setOrientation(1);setPadding(dp(14),dp(10),dp(14),dp(12));setBackground(premiumCard());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(5));setLayoutParams(lp);
            cardText(this,"◷  Entertainment daily limit",17,white,true);current=cardText(this,"Select a time limit",12,0xffc8c3b8,false);
            for(int i=0;i<values.length;i+=4){LinearLayout row=new LinearLayout(MainActivity.this);row.setOrientation(0);addView(row);for(int j=i;j<Math.min(i+4,values.length);j++){final int n=values[j];Button chip=new Button(MainActivity.this);chip.setText(n<0?"Unlimited":n>=60?(n%60==0?(n/60)+"h":"1.5h"):n+"m");chip.setAllCaps(false);chip.setTextSize(11);chip.setPadding(0,0,0,0);chip.setMinHeight(0);chip.setMinimumHeight(0);LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,dp(38),1);cell.setMargins(dp(2),dp(3),dp(2),dp(3));row.addView(chip,cell);chips.add(chip);chip.setOnClickListener(v->{touched=true;custom=false;selected=n;setPickers(n);paintChips();});}}
            cardText(this,"Custom limit",14,white,true);LinearLayout row=new LinearLayout(MainActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);hours=timeSpinner(24," h");minutes=timeSpinner(59," m");row.addView(hours,new LinearLayout.LayoutParams(0,dp(48),1));row.addView(minutes,new LinearLayout.LayoutParams(0,dp(48),1));addView(row);
            Button save=graphicButton("Set selected limit",()->save(false));addView(save,new LinearLayout.LayoutParams(-1,dp(44)));
            Button customSave=graphicButton("Set custom time",()->save(true));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(44));cp.topMargin=dp(6);addView(customSave,cp);paintChips();
        }
        void save(boolean useCustom){if(!uidOk(id)){msg("Select a child first.");return;}int n=useCustom?Math.min(1440,hours.getSelectedItemPosition()*60+minutes.getSelectedItemPosition()):selected;controls(user,id).child("total").setValue(n).addOnSuccessListener(x->{touched=false;showValue((long)n);msg("Daily limit saved.");}).addOnFailureListener(MainActivity.this::error);}
        Spinner timeSpinner(int max,String suffix){Spinner s=new Spinner(MainActivity.this);ArrayList<String> options=new ArrayList<>();for(int i=0;i<=max;i++)options.add(i+suffix);s.setAdapter(new ArrayAdapter<String>(MainActivity.this,android.R.layout.simple_spinner_dropdown_item,options));s.setBackground(premiumCard());return s;}
        void setPickers(int n){int x=Math.max(0,n);hours.setSelection(x/60);minutes.setSelection(x%60);}
        void bind(String next){if(!next.equals(id)){id=next;touched=false;showValue(null);}}
        void showValue(Long n){current.setText(n==null?"No daily limit saved":n<0?"Saved: Unlimited":"Saved: "+duration(n));if(!touched){selected=n==null?-1:n.intValue();setPickers(selected);paintChips();}}
        void paintChips(){for(int i=0;i<chips.size();i++){Button c=chips.get(i);boolean active=selected==values[i];c.setBackground(active?goldButton():premiumCard());c.setTextColor(active?dark:white);}}
    }
    LinearLayout nestedCard(LinearLayout target){LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setBackground(premiumCard());p.setPadding(dp(14),dp(10),dp(14),dp(10));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(5));target.addView(p,lp);return p;}
    void renderDevicePanel(LinearLayout container,FirebaseUser u,String id){
        container.removeAllViews();ImageView hero=new ImageView(this);hero.setImageResource(R.drawable.control_hero);hero.setContentDescription("Family device controls");container.addView(hero,new LinearLayout.LayoutParams(-1,dp(130)));cardText(container,"Manage your child's device",17,white,true).setGravity(Gravity.CENTER);
        cardText(container,"Changes apply when the child service is online and permissions are enabled.",12,0xffc8c3b8,false).setGravity(Gravity.CENTER);
        DatabaseReference ref=controls(u,id);ref.get().addOnSuccessListener(data->{if(!active||!container.isAttachedToWindow())return;
            LinearLayout sliders=nestedCard(container);addControlSlider(sliders,ref,"brightness","☼  Brightness",10,100,data.child("brightness").getValue(Long.class));addControlSlider(sliders,ref,"volume","♫  Media volume",0,100,data.child("volume").getValue(Long.class));
            Button lock=graphicButton("▣   Lock now",()->new AlertDialog.Builder(this).setTitle("Lock screen once?").setMessage("Normal Android unlock and emergency access remain available.").setNegativeButton("Cancel",null).setPositiveButton("Lock",(d,i)->ref.child("lockAt").setValue(ServerValue.TIMESTAMP).addOnSuccessListener(x->msg("Lock command sent.")).addOnFailureListener(this::error)).show());container.addView(lock,new LinearLayout.LayoutParams(-1,dp(52)));
            controlToggle(container,ref,"internetEnabled","Internet filter","Pause or apply selected app internet restrictions. Child VPN required.",!Boolean.FALSE.equals(data.child("internetEnabled").getValue(Boolean.class)));
            Button choose=graphicButton("Choose internet apps",()->installedApps(u,id));container.addView(choose,new LinearLayout.LayoutParams(-1,dp(42)));
            controlToggle(container,ref,"familyEnabled","Family controls","Pause or resume app time-limit policies. Child consent and permissions required.",!Boolean.FALSE.equals(data.child("familyEnabled").getValue(Boolean.class)));
            controlToggle(container,ref,"bedtimeEnabled","Bedtime mode","Automatically lock once during bedtime when safe, then restrict all eligible apps, including Always Available, until the end. Phone and emergency access remain available.",Boolean.TRUE.equals(data.child("bedtimeEnabled").getValue(Boolean.class)));
            LinearLayout schedule=nestedCard(container);Long start=data.child("bedtimeStart").getValue(Long.class),end=data.child("bedtimeEnd").getValue(Long.class);
            TextView period=cardText(schedule,clockLabel(start==null?1260:start.intValue())+" – "+clockLabel(end==null?420:end.intValue()),17,gold,true);cardText(schedule,"Schedule uses the child phone’s local time. At the end, normal daily and individual limits resume. Keep family controls enabled.",12,0xffc8c3b8,false);
            Button edit=graphicButton("Set bedtime hours",()->new TimePickerDialog(this,(picker,h,m)->new TimePickerDialog(this,(finish,eh,em)->{int st=h*60+m,en=eh*60+em;if(st==en){msg("Choose different start and end times.");return;}Map<String,Object> change=new HashMap<>();change.put("bedtimeStart",st);change.put("bedtimeEnd",en);ref.updateChildren(change).addOnSuccessListener(x->{period.setText(clockLabel(st)+" – "+clockLabel(en));msg("Bedtime saved.");}).addOnFailureListener(this::error);},7,0,true).show(),21,0,true).show());schedule.addView(edit,new LinearLayout.LayoutParams(-1,dp(42)));
        }).addOnFailureListener(this::error);
    }
    String clockLabel(int n){return String.format(Locale.US,"%02d:%02d",n/60,n%60);}
    void addControlSlider(LinearLayout p,DatabaseReference ref,String key,String title,int min,int max,Long stored){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.addView(graphicText(title,16,white,true),new LinearLayout.LayoutParams(0,-2,1));int initial=stored==null?50:Math.max(min,Math.min(max,stored.intValue()));TextView value=graphicText(stored==null?"Not set":initial+"%",14,gold,true);row.addView(value);p.addView(row);
        LinearLayout track=new LinearLayout(this);track.setGravity(Gravity.CENTER_VERTICAL);track.addView(graphicText(key.equals("brightness")?"◌":"♪",18,gold,false));SeekBar slider=new SeekBar(this);slider.setMax(max-min);slider.setProgress(initial-min);slider.setProgressTintList(android.content.res.ColorStateList.valueOf(gold));slider.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffffdf96));slider.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff49453e));track.addView(slider,new LinearLayout.LayoutParams(0,dp(48),1));track.addView(graphicText(key.equals("brightness")?"☀":"♫",21,gold,true));p.addView(track);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int n,boolean user){if(user)value.setText((min+n)+"%");}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){ref.child(key).setValue(min+b.getProgress()).addOnSuccessListener(x->msg("Control value saved.")).addOnFailureListener(MainActivity.this::error);}});
    }
    void controlToggle(LinearLayout target,DatabaseReference ref,String key,String title,String description,boolean initial){
        LinearLayout p=nestedCard(target);Switch sw=new Switch(this);sw.setText(title);sw.setTextColor(white);sw.setTextSize(17);sw.setTypeface(null,Typeface.BOLD);sw.setChecked(initial);sw.setThumbTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xffffdf96,0xffb2ada3}));sw.setTrackTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xffbb8e3d,0xff55514c}));p.addView(sw);cardText(p,description,12,0xffc8c3b8,false);sw.setOnCheckedChangeListener((v,on)->ref.child(key).setValue(on).addOnSuccessListener(x->msg("Policy saved.")).addOnFailureListener(this::error));
    }
    void controlNumber(FirebaseUser u,String id,String key,String title,int max,int min,String hint){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        DatabaseReference ref=controls(u,id).child(key);ref.get().addOnSuccessListener(data->{if(!active)return;EditText e=dialogField(hint,false);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED);Long old=data.getValue(Long.class);if(old!=null)e.setText(old.toString());
            new AlertDialog.Builder(this).setTitle(title).setMessage(hint).setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,i)->{try{int n=Integer.parseInt(val(e));if(n<min||n>max)throw new Exception();ref.setValue(n).addOnSuccessListener(x->msg("Saved. Child service must be enabled to apply.")).addOnFailureListener(this::error);}catch(Exception ex){msg("Invalid value.");}}).show();
        }).addOnFailureListener(this::error);
    }
    void deviceControls(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        new AlertDialog.Builder(this).setTitle("Device controls").setItems(new String[]{"Brightness (10–100%)","Media volume (0–100%)","Lock screen once","Per-app internet access"},(d,i)->{
            if(i==0)controlNumber(u,id,"brightness","Brightness",100,10,"Brightness percent");
            else if(i==1)controlNumber(u,id,"volume","Media volume",100,0,"Media volume percent");
            else if(i==2)new AlertDialog.Builder(this).setTitle("Lock screen once?").setMessage("The child can unlock with their normal Android credential. Emergency access remains available.").setNegativeButton("Cancel",null).setPositiveButton("Lock",(q,k)->controls(u,id).child("lockAt").setValue(ServerValue.TIMESTAMP).addOnSuccessListener(x->msg("Lock command sent.")).addOnFailureListener(this::error)).show();
            else internetApps(u,id);
        }).show();
    }
    void controlStatus(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        db.child("controlReports").child(id).child(u.getUid()).get().addOnSuccessListener(data->{if(!active)return;Long ts=data.child("updatedAt").getValue(Long.class);String state=data.child("state").getValue(String.class);new AlertDialog.Builder(this).setTitle("Child controls status").setMessage(ts==null?"No control service report yet. On Kids 360 Home, open Control connection and Repair control setup.":state+"\nLast report: "+new Date(ts)+"\n"+(System.currentTimeMillis()-ts>120000?"Report stale. Check child service, internet and Firebase rules.":"Recent report received. Individual features may require further permissions.")).setPositiveButton("Close",null).show();}).addOnFailureListener(this::error);
    }
    void internetApps(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        db.child("controlReports").child(id).child(u.getUid()).child("apps").get().addOnSuccessListener(data->{if(!active)return;ArrayList<String> keys=new ArrayList<>(),names=new ArrayList<>();for(DataSnapshot item:data.getChildren()){String n=item.child("name").getValue(String.class);if(n!=null&&item.getKey()!=null){keys.add(item.getKey());names.add(n);}}
            if(keys.isEmpty()){msg("Enable child family controls first to get the app list.");return;}
            new AlertDialog.Builder(this).setTitle("Internet access • selected apps").setItems(names.toArray(new String[0]),(d,i)->{
                DatabaseReference ref=controls(u,id).child("internet").child(keys.get(i));
                ref.get().addOnSuccessListener(old->{if(!active)return;boolean blocked=Boolean.TRUE.equals(old.getValue(Boolean.class));new AlertDialog.Builder(this).setTitle(names.get(i)).setMessage((blocked?"Internet block requested":"Internet allowed")+"\nThe child must enable the local VPN filter.").setNegativeButton("Cancel",null).setPositiveButton(blocked?"Allow internet":"Block internet",(q,k)->ref.setValue(blocked?null:true).addOnSuccessListener(x->msg("Internet policy saved. Check child VPN notification.")).addOnFailureListener(this::error)).show();}).addOnFailureListener(this::error);
            }).setNegativeButton("Close",null).show();
        }).addOnFailureListener(this::error);
    }
    void controlApps(FirebaseUser u,String id){installedApps(u,id);}
    GradientDrawable appsOutline(int radius,int border,int fill){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));d.setStroke(dp(1),border);return d;
    }
    Dialog appsDialog(LinearLayout layout,boolean tall){
        Dialog d=new Dialog(this);d.requestWindowFeature(Window.FEATURE_NO_TITLE);d.setContentView(layout);
        Window window=d.getWindow();
        if(window!=null){window.setBackgroundDrawableResource(android.R.color.transparent);window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.72f);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}
        d.setCanceledOnTouchOutside(false);d.show();
        int width=Math.min(getResources().getDisplayMetrics().widthPixels-dp(24),dp(520));
        if(window!=null){int height=tall?(int)(getResources().getDisplayMetrics().heightPixels*.84f):WindowManager.LayoutParams.WRAP_CONTENT;window.setLayout(width,height);window.setGravity(Gravity.CENTER);}
        return d;
    }
    LinearLayout appsSurface(){
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setPadding(dp(14),dp(16),dp(14),dp(14));
        GradientDrawable frame=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff30291d,0xff191713,0xff10100e});frame.setCornerRadius(dp(25));frame.setStroke(dp(2),gold);layout.setBackground(frame);layout.setFocusableInTouchMode(true);layout.requestFocus();return layout;
    }
    void appsHeader(LinearLayout layout,String title,String sub){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,0,0,dp(12));
        FrameLayout tile=new FrameLayout(this);tile.setBackground(appsOutline(14,0xffa5813c,0xff3b301d));FeatureIcon icon=new FeatureIcon(2);FrameLayout.LayoutParams iconParams=new FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER);tile.addView(icon,iconParams);row.addView(tile,new LinearLayout.LayoutParams(dp(50),dp(50)));
        LinearLayout words=new LinearLayout(this);words.setOrientation(1);words.setPadding(dp(12),0,0,0);words.addView(graphicText(title,22,white,true));TextView subtitle=graphicText(sub,12,0xffc8c3b8,false);subtitle.setPadding(0,dp(4),0,0);words.addView(subtitle);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));layout.addView(row);
    }
    Button appsAction(String name,boolean primary,Runnable action){
        Button b=graphicButton(name,action);if(!primary){b.setBackground(appsOutline(22,gold,0xff1c1a16));b.setTextColor(white);}else{GradientDrawable d=goldButton();d.setCornerRadius(dp(22));b.setBackground(d);}return b;
    }
    void appsFooter(LinearLayout layout,Button left,Button right){
        LinearLayout footer=new LinearLayout(this);footer.setGravity(Gravity.CENTER_VERTICAL);footer.setPadding(0,dp(12),0,0);
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,dp(46),1);l.rightMargin=dp(8);footer.addView(left,l);footer.addView(right,new LinearLayout.LayoutParams(0,dp(46),1));layout.addView(footer);
    }
    void installedApps(FirebaseUser u,String id){installedApps(u,id,"",0);}
    void installedApps(FirebaseUser u,String id,String query,int filterIndex){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        DatabaseReference base=db.child("installedApps").child(id).child(u.getUid());
        base.get().addOnSuccessListener(catalog->db.child("controlReports").child(id).child(u.getUid()).get().addOnSuccessListener(report->controls(u,id).get().addOnSuccessListener(policy->{
            if(!active)return;
            DataSnapshot items=catalog.child("apps");final boolean legacy=!items.exists();if(legacy)items=report.child("apps");
            ArrayList<String> keys=new ArrayList<>();HashMap<String,DataSnapshot> appData=new HashMap<>();
            for(DataSnapshot item:items.getChildren())if(item.getKey()!=null&&item.child("name").exists()){keys.add(item.getKey());appData.put(item.getKey(),item);}
            keys.sort((x,y)->String.valueOf(appData.get(x).child("name").getValue()).compareToIgnoreCase(String.valueOf(appData.get(y).child("name").getValue())));
            LinearLayout layout=appsSurface();Long stamp=catalog.child("updatedAt").getValue(Long.class);
            String sync=legacy?"Limited usage report":stamp==null?"Awaiting child sync":"Last sync "+new java.text.SimpleDateFormat("dd MMM, HH:mm",Locale.getDefault()).format(new Date(stamp));
            int controllable=0;for(String key:keys)if(legacy||Boolean.TRUE.equals(appData.get(key).child("controllable").getValue(Boolean.class)))controllable++;
            appsHeader(layout,"All installed apps",keys.size()+" reported • "+controllable+" controllable\n"+sync);
            LinearLayout searchBox=new LinearLayout(this);searchBox.setGravity(Gravity.CENTER_VERTICAL);searchBox.setPadding(dp(12),0,dp(8),0);searchBox.setBackground(appsOutline(24,0xffb78b42,0xff191815));
            TextView searchIcon=graphicText("⌕",26,gold,true);searchBox.addView(searchIcon);
            EditText search=new EditText(this);search.setSingleLine(true);search.setTextSize(14);search.setTextColor(white);search.setHintTextColor(0xffa6a199);search.setHint("Search apps or package name");search.setBackgroundColor(android.graphics.Color.TRANSPARENT);search.setPadding(dp(8),0,0,0);search.setText(query);searchBox.addView(search,new LinearLayout.LayoutParams(0,dp(46),1));layout.addView(searchBox);
            Spinner filter=new Spinner(this);filter.setPadding(dp(12),0,dp(10),0);filter.setBackground(appsOutline(22,0xff967037,0xff2b2418));
            String[] labels={"All installed apps","Controllable","Entertainment","Always available","Always blocked","Protected"};
            filter.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));
            LinearLayout.LayoutParams filterLp=new LinearLayout.LayoutParams(-1,dp(44));filterLp.setMargins(0,dp(8),0,dp(8));layout.addView(filter,filterLp);filter.setSelection(Math.min(labels.length-1,Math.max(0,filterIndex)));
            TextView count=graphicText("",11,0xffb8b0a1,false);count.setPadding(dp(3),0,0,dp(5));layout.addView(count);
            ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));list.setDividerHeight(dp(6));list.setVerticalScrollBarEnabled(true);list.setCacheColorHint(android.graphics.Color.TRANSPARENT);layout.addView(list,new LinearLayout.LayoutParams(-1,0,1));
            TextView empty=graphicText("No matching apps",14,0xffb8b0a1,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(24),0,dp(24));empty.setVisibility(View.GONE);layout.addView(empty,new LinearLayout.LayoutParams(-1,0,1));list.setEmptyView(empty);
            ArrayList<String> shown=new ArrayList<>();android.util.LruCache<String,android.graphics.Bitmap> icons=new android.util.LruCache<>(96);
            android.widget.BaseAdapter adapter=new android.widget.BaseAdapter(){
                public int getCount(){return shown.size();}public Object getItem(int i){return shown.get(i);}public long getItemId(int i){return i;}
                public View getView(int pos,View old,android.view.ViewGroup parent){
                    String key=shown.get(pos);DataSnapshot item=appData.get(key);boolean eligible=legacy||Boolean.TRUE.equals(item.child("controllable").getValue(Boolean.class));
                    DataSnapshot app=policy.child("apps").child(key);boolean blocked=Boolean.TRUE.equals(app.child("blocked").getValue(Boolean.class));boolean net=Boolean.TRUE.equals(policy.child("internet").child(key).getValue(Boolean.class));Long limit=app.child("limit").getValue(Long.class);Long m=report.child("apps").child(key).child("minutes").getValue(Long.class);
                    LinearLayout row=new LinearLayout(MainActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(64));row.setPadding(dp(8),dp(8),dp(8),dp(8));row.setBackground(appsOutline(13,0xff3c352a,0xff24211c));
                    ImageView icon=new ImageView(MainActivity.this);icon.setImageResource(R.drawable.japz_mark);android.graphics.Bitmap bitmap=icons.get(key);
                    if(bitmap==null){String raw=item.child("icon").getValue(String.class);if(raw!=null&&raw.length()<=8192)try{byte[] bytes=android.util.Base64.decode(raw,android.util.Base64.DEFAULT);android.graphics.BitmapFactory.Options opt=new android.graphics.BitmapFactory.Options();opt.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);if(opt.outWidth>0&&opt.outHeight>0&&opt.outWidth<=64&&opt.outHeight<=64){opt.inJustDecodeBounds=false;bitmap=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);if(bitmap!=null)icons.put(key,bitmap);}}catch(Exception ignored){}}
                    if(bitmap!=null)icon.setImageBitmap(bitmap);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);row.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));
                    LinearLayout texts=new LinearLayout(MainActivity.this);texts.setOrientation(1);texts.setPadding(dp(9),0,dp(5),0);TextView name=graphicText(item.child("name").getValue(String.class),14,white,true);name.setMaxLines(2);texts.addView(name);
                    String detail=!eligible?"Protected / background • read-only":(Boolean.TRUE.equals(item.child("system").getValue(Boolean.class))?"Preinstalled • ":"")+(m==null?"Usage unavailable":"◷ "+duration(m))+(limit!=null&&limit>=0?" • "+duration(limit)+" limit":"")+(net?" • Internet restricted":"");
                    TextView description=graphicText(detail,11,0xffc8c3b8,false);description.setMaxLines(2);description.setPadding(0,dp(3),0,0);texts.addView(description);row.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
                    Long installed=item.child("firstInstalledAt").getValue(Long.class),reviewSince=policy.child("reviewSince").getValue(Long.class),approved=policy.child("approvedInstalls").child(key).getValue(Long.class);boolean review=installed!=null&&reviewSince!=null&&installed>=reviewSince&&!installed.equals(approved);boolean available=Boolean.TRUE.equals(policy.child("alwaysAllow").child(key).getValue(Boolean.class));String state=!eligible?"Protected":blocked?"Blocked":review?"Review":available?"Always available":"Entertainment";int color=blocked&&eligible?0xffeeb7a2:gold;TextView badge=graphicText(state,11,color,true);badge.setGravity(Gravity.CENTER);badge.setPadding(dp(7),dp(5),dp(7),dp(5));badge.setBackground(appsOutline(16,blocked&&eligible?0xff96604e:0xff9b7838,0xff1d1a15));row.addView(badge);
                    return row;
                }
            };
            list.setAdapter(adapter);
            Runnable refresh=()->{shown.clear();String q=val(search).toLowerCase(Locale.ROOT);int mode=filter.getSelectedItemPosition();for(String k:keys){DataSnapshot item=appData.get(k);boolean eligible=legacy||Boolean.TRUE.equals(item.child("controllable").getValue(Boolean.class));boolean blocked=Boolean.TRUE.equals(policy.child("apps").child(k).child("blocked").getValue(Boolean.class));String n=String.valueOf(item.child("name").getValue());if((n+" "+k.replace('~','.')).toLowerCase(Locale.ROOT).contains(q)&&(mode==0||mode==1&&eligible||mode==2&&eligible&&!blocked&&!Boolean.TRUE.equals(policy.child("alwaysAllow").child(k).getValue(Boolean.class))||mode==3&&eligible&&!blocked&&Boolean.TRUE.equals(policy.child("alwaysAllow").child(k).getValue(Boolean.class))||mode==4&&eligible&&blocked||mode==5&&!eligible))shown.add(k);}count.setText(shown.size()+" of "+keys.size()+" apps • Saved policy");empty.setText(keys.isEmpty()?"No apps reported. Check child setup and permissions.":"No matching apps");adapter.notifyDataSetChanged();};
            search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int st,int c,int a){}public void onTextChanged(CharSequence t,int st,int before,int count){refresh.run();}public void afterTextChanged(android.text.Editable e){}});
            filter.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> p,View v,int i,long l){refresh.run();}public void onNothingSelected(android.widget.AdapterView<?> p){}});
            Dialog[] dialog={null};appsFooter(layout,appsAction("Close",false,()->{if(dialog[0]!=null)dialog[0].dismiss();}),appsAction("↻  Refresh",true,()->{String q=val(search);int mode=filter.getSelectedItemPosition();dialog[0].dismiss();installedApps(u,id,q,mode);}));
            list.setOnItemClickListener((par,v,pos,rowId)->{String key=shown.get(pos);DataSnapshot item=appData.get(key);String name=item.child("name").getValue(String.class);boolean eligible=legacy||Boolean.TRUE.equals(item.child("controllable").getValue(Boolean.class));if(!eligible){new AlertDialog.Builder(this).setTitle(name).setMessage(key.replace('~','.')+"\nProtected application. Blocking and time restrictions are unavailable.").setPositiveButton("Close",null).show();return;}String q=val(search);int mode=filter.getSelectedItemPosition();dialog[0].dismiss();appPolicyDialog(u,id,key,name,Boolean.TRUE.equals(item.child("system").getValue(Boolean.class)),()->installedApps(u,id,q,mode));});
            refresh.run();dialog[0]=appsDialog(layout,true);
        }).addOnFailureListener(this::error)).addOnFailureListener(this::error)).addOnFailureListener(this::error);
    }
    void appInstallManager(FirebaseUser u,String id){
        if(!uidOk(id)){msg("Connect a child first.");return;}
        DatabaseReference ref=controls(u,id);
        ref.get().addOnSuccessListener(p->db.child("installedApps").child(id).child(u.getUid()).get().addOnSuccessListener(inv->db.child("appChanges").child(id).child(u.getUid()).get().addOnSuccessListener(changes->{
            if(!active)return;
            LinearLayout content=appsSurface();appsHeader(content,"App installation & removal","Review new eligible apps");
            LinearLayout setting=nestedCard(content);Switch review=new Switch(this);review.setText("Require approval for new apps");review.setTextColor(white);Long since=p.child("reviewSince").getValue(Long.class);review.setChecked(since!=null);setting.addView(review);
            cardText(setting,"New eligible apps installed after enabling this switch need approval before use while child controls are active. Android installation itself is not blocked.",12,0xffc8c3b8,false);
            review.setOnCheckedChangeListener((v,on)->{review.setEnabled(false);(on?ref.child("reviewSince").setValue(ServerValue.TIMESTAMP):ref.child("reviewSince").removeValue()).addOnSuccessListener(z->{msg("New app review policy saved. Refresh to see changes.");review.setEnabled(true);}).addOnFailureListener(e->{msg("Could not save review policy.");review.setEnabled(true);});});
            cardText(content,"Pending app approvals",17,gold,true);int pending=0;
            if(since!=null)for(DataSnapshot item:inv.child("apps").getChildren()){
                if(!Boolean.TRUE.equals(item.child("controllable").getValue(Boolean.class)))continue;
                Long t=item.child("firstInstalledAt").getValue(Long.class);String key=item.getKey(),name=item.child("name").getValue(String.class);
                if(t==null||key==null||t<since||t.equals(p.child("approvedInstalls").child(key).getValue(Long.class)))continue;
                if(++pending>100)break;
                LinearLayout row=nestedCard(content);cardText(row,name==null?key:name,15,white,true);Button approve=appsAction("Approve use",true,()->ref.child("approvedInstalls").child(key).setValue(t).addOnSuccessListener(z->{row.removeAllViews();cardText(row,(name==null?key:name)+" • Approved",14,gold,true);}).addOnFailureListener(this::error));row.addView(approve,new LinearLayout.LayoutParams(-1,dp(40)));
            }
            if(pending==0)cardText(content,"No pending approvals in the latest report.",13,0xffc8c3b8,false);
            cardText(content,"Latest detected app changes",17,gold,true);Long updated=changes.child("updatedAt").getValue(Long.class);if(updated!=null)cardText(content,new Date(updated).toString(),12,0xffc8c3b8,false);
            int count=0;for(DataSnapshot item:changes.child("apps").getChildren()){
                if(++count>100)break;String name=item.child("name").getValue(String.class),type=item.child("type").getValue(String.class);cardText(nestedCard(content),("installed".equals(type)?"＋ Added  ":"− Removed  ")+(name==null?item.getKey():name),14,white,true);
            }
            if(count==0)cardText(content,"No changes reported since the initial app inventory.",13,0xffc8c3b8,false);
            cardText(content,"For removal requests, choose an app in Installed Apps and enable Request removal. The child reviews it in Kids 360.",12,0xffc8c3b8,false);
            Dialog[] d={null};appsFooter(content,appsAction("Close",false,()->d[0].dismiss()),appsAction("Refresh",true,()->{d[0].dismiss();appInstallManager(u,id);}));
            ScrollView scroll=new ScrollView(this);LinearLayout wrapper=appsSurface();content.setBackgroundColor(android.graphics.Color.TRANSPARENT);scroll.addView(content);wrapper.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));d[0]=appsDialog(wrapper,true);
        }).addOnFailureListener(this::error)).addOnFailureListener(this::error)).addOnFailureListener(this::error);
    }
    void childRemovalRequests(FirebaseUser u){
        String p=childParent;if(!uidOk(p))return;
        db.child("controls").child(u.getUid()).child(p).child("removeRequests").get().addOnSuccessListener(data->{
            if(!active||!p.equals(childParent))return;ArrayList<String> packages=new ArrayList<>(),names=new ArrayList<>();android.content.pm.PackageManager pm=getPackageManager();
            for(DataSnapshot x:data.getChildren()){if(!Boolean.TRUE.equals(x.getValue(Boolean.class))||x.getKey()==null)continue;String pkg=x.getKey().replace('~','.');
                if(!pkg.matches("[A-Za-z0-9_.]+")||pkg.equals(getPackageName())||pkg.equals("com.japz.family360.parent"))continue;
                try{android.content.pm.ApplicationInfo a=pm.getApplicationInfo(pkg,0);if((a.flags&(android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0||pm.getLaunchIntentForPackage(pkg)==null)continue;packages.add(pkg);names.add(pm.getApplicationLabel(a).toString());}catch(Exception ignored){}
            }
            if(names.isEmpty()){msg("No installed apps requested for removal.");return;}
            new AlertDialog.Builder(this).setTitle("Parent removal requests").setItems(names.toArray(new String[0]),(d,i)->new AlertDialog.Builder(this).setTitle(names.get(i)).setMessage("Your parent requested that this app be removed. You can choose whether to open Android's app settings. No app is removed automatically.").setNegativeButton("Not now",null).setPositiveButton("Open app settings",(q,k)->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+packages.get(i))));}catch(Exception ex){msg("App settings unavailable.");}}).show()).setNegativeButton("Close",null).show();
        }).addOnFailureListener(this::error);
    }
    void appPolicyDialog(FirebaseUser u,String id,String key,String name){appPolicyDialog(u,id,key,name,false,()->{});}
    void appPolicyDialog(FirebaseUser u,String id,String key,String name,boolean preinstalled,Runnable back){
        DatabaseReference ref=controls(u,id);ref.get().addOnSuccessListener(x->{if(!active)return;
            LinearLayout layout=appsSurface();appsHeader(layout,name,key.replace('~','.'));
            LinearLayout blockCard=nestedCard(layout);Switch block=new Switch(this);block.setText("Block app");block.setTextColor(white);block.setChecked(Boolean.TRUE.equals(x.child("apps").child(key).child("blocked").getValue(Boolean.class)));blockCard.addView(block);cardText(blockCard,"Prevent use of this eligible app when child controls are active.",12,0xffc8c3b8,false);
            LinearLayout categoryCard=nestedCard(layout);Switch available=new Switch(this);available.setText("Always available");available.setTextColor(white);available.setChecked(!block.isChecked()&&Boolean.TRUE.equals(x.child("alwaysAllow").child(key).getValue(Boolean.class)));categoryCard.addView(available);cardText(categoryCard,"Exempt from entertainment limit and group block. Individual limits and other restrictions still apply.",12,0xffc8c3b8,false);block.setOnCheckedChangeListener((v,on)->{if(on)available.setChecked(false);});available.setOnCheckedChangeListener((v,on)->{if(on)block.setChecked(false);});
            LinearLayout netCard=nestedCard(layout);Switch internet=new Switch(this);internet.setText("Block internet");internet.setTextColor(white);internet.setChecked(Boolean.TRUE.equals(x.child("internet").child(key).getValue(Boolean.class)));netCard.addView(internet);cardText(netCard,"Requires the local VPN filter on the child device.",12,0xffc8c3b8,false);
            for(Switch sw:new Switch[]{block,internet,available}){sw.setThumbTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xffffdf96,0xffb2ada3}));sw.setTrackTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xffbb8e3d,0xff55514c}));}
            LinearLayout removalCard=nestedCard(layout);Switch removal=new Switch(this);removal.setText("Request removal");removal.setTextColor(white);removal.setChecked(Boolean.TRUE.equals(x.child("removeRequests").child(key).getValue(Boolean.class)));removalCard.addView(removal);if(preinstalled){removal.setChecked(false);removal.setEnabled(false);}cardText(removalCard,preinstalled?"Preinstalled app removal is not supported. Usage and internet controls remain available.":"Child can review and open Android app settings.",12,0xffc8c3b8,false);
            LinearLayout limitCard=nestedCard(layout);cardText(limitCard,"Daily app limit",16,white,true);Long old=x.child("apps").child(key).child("limit").getValue(Long.class);int initial=old==null?-1:old.intValue();
            Switch unlimited=new Switch(this);unlimited.setText("Unlimited time");unlimited.setTextColor(white);unlimited.setChecked(initial<0);limitCard.addView(unlimited);
            LinearLayout time=new LinearLayout(this);time.setGravity(Gravity.CENTER_VERTICAL);Spinner hours=new Spinner(this),minutes=new Spinner(this);
            ArrayList<String> hh=new ArrayList<>(),mm=new ArrayList<>();for(int i=0;i<=24;i++)hh.add(i+" h");for(int i=0;i<60;i++)mm.add(i+" m");
            hours.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,hh));minutes.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,mm));hours.setSelection(Math.max(0,initial)/60);minutes.setSelection(Math.max(0,initial)%60);time.addView(hours,new LinearLayout.LayoutParams(0,dp(44),1));time.addView(minutes,new LinearLayout.LayoutParams(0,dp(44),1));limitCard.addView(time);time.setVisibility(initial<0?View.GONE:View.VISIBLE);unlimited.setOnCheckedChangeListener((v,on)->time.setVisibility(on?View.GONE:View.VISIBLE));
            Dialog[] dialog={null};boolean[] saving={false};TextView feedback=graphicText("",12,gold,false);layout.addView(feedback);
            appsFooter(layout,appsAction("Cancel",false,()->{if(!saving[0]){dialog[0].dismiss();back.run();}}),appsAction("Save policy",true,()->{if(saving[0])return;int n=unlimited.isChecked()?-1:Math.min(1440,hours.getSelectedItemPosition()*60+minutes.getSelectedItemPosition());Map<String,Object> changes=new HashMap<>();changes.put("apps/"+key+"/blocked",block.isChecked());changes.put("alwaysAllow/"+key,available.isChecked()?true:null);changes.put("apps/"+key+"/limit",n);changes.put("internet/"+key,internet.isChecked()?true:null);changes.put("removeRequests/"+key,!preinstalled&&removal.isChecked()?true:null);saving[0]=true;feedback.setText("Saving…");ref.updateChildren(changes).addOnSuccessListener(y->{saving[0]=false;dialog[0].dismiss();if(active){msg("App policy saved.");back.run();}}).addOnFailureListener(e->{saving[0]=false;feedback.setText("Could not save. Check connection and permissions.");});}));
            ScrollView scroll=new ScrollView(this);LinearLayout wrapper=appsSurface();layout.setBackgroundColor(android.graphics.Color.TRANSPARENT);scroll.addView(layout);wrapper.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));dialog[0]=appsDialog(wrapper,true);
        }).addOnFailureListener(this::error);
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
