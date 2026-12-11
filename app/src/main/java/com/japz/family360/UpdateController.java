package com.japz.family360;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;

final class UpdateController {
    private static final String API="https://api.github.com/repos/japsharis/JAPZ-Family-360/releases/latest";
    private static final String ROOT="https://github.com/japsharis/JAPZ-Family-360/releases/download/";
    private static final long MAX_APK=100L*1024*1024;
    private final MainActivity a;
    private final SharedPreferences prefs;
    private boolean checking=false, downloading=false;
    private long lastCheck=0;
    private volatile boolean cancelled=false;
    private AlertDialog prompt;
    private ProgressDialog progress;
    private File pending;
    UpdateController(MainActivity activity){a=activity;prefs=a.getSharedPreferences("public_release_updates",0);}
    void stop(){
        if(prompt!=null){prompt.dismiss();prompt=null;}
        cancelled=true;
        if(progress!=null){progress.dismiss();progress=null;}
    }
    private boolean active(){return a.updateScreenActive();}
    private void status(String s){if(active())a.msg(s);}
    private String assetName(){return BuildConfig.IS_PARENT?"JAPZ-Family360-Parent.apk":"JAPZ-Kids360-Child.apk";}
    private static final class Release {
        int version; String tag,name,url,digest,notes; long size;
    }
    void check(boolean manual){
        if(checking||downloading||!active())return;
        long t=SystemClock.elapsedRealtime();
        if(!manual&&lastCheck!=0&&t-lastCheck<60000)return;
        lastCheck=t;checking=true;
        new Thread(()->{
            try {
                Release rel=latest();
                a.runOnUiThread(()->{
                    checking=false;if(!active())return;
                    if(rel==null||rel.version<=BuildConfig.VERSION_CODE){if(manual)status("No newer published update found.");return;}
                    long now=System.currentTimeMillis(),last=prefs.getLong("shownAt",0);
                    if(!manual&&prefs.getInt("shownVersion",0)==rel.version&&now>=last&&now-last<86400000L)return;
                    if(prompt!=null&&prompt.isShowing())return;
                    prompt=new AlertDialog.Builder(a).setTitle("New update available")
                        .setMessage("Installed: "+BuildConfig.VERSION_NAME+"\nAvailable: "+rel.name+"\n\n"+rel.notes+"\n\nDownload the APK directly here. Android will ask you to confirm installation.")
                        .setPositiveButton("Update Now",(d,i)->download(rel))
                        .setNegativeButton("Later",null).create();
                    prompt.show();prefs.edit().putInt("shownVersion",rel.version).putLong("shownAt",now).apply();
                });
            }catch(Exception e){a.runOnUiThread(()->{checking=false;if(manual)status("Update check failed. Check your connection and try again.");});}
        },"release-check").start();
    }
    private Release latest() throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(API).openConnection();
        c.setConnectTimeout(12000);c.setReadTimeout(15000);c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","JAPZ-Family360-Android");c.setInstanceFollowRedirects(false);
        try{
            int code=c.getResponseCode();if(code==404)return null;if(code!=200)throw new IOException("HTTP "+code);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>1024*1024)throw new IOException("Response too large");bytes.write(b,0,n);}}
            JSONObject j=new JSONObject(bytes.toString("UTF-8"));
            if(j.optBoolean("draft")||j.optBoolean("prerelease"))return null;
            String tag=j.getString("tag_name");if(!tag.matches("v[1-9][0-9]{0,8}"))return null;
            Release r=new Release();r.tag=tag;r.version=Integer.parseInt(tag.substring(1));r.name=j.optString("name",tag);String notes=j.optString("body","New version available.");r.notes=notes.substring(0,Math.min(notes.length(),500));
            JSONArray assets=j.getJSONArray("assets");
            for(int i=0;i<assets.length();i++){JSONObject x=assets.getJSONObject(i);if(!assetName().equals(x.optString("name")))continue;
                String url=x.getString("browser_download_url"),digest=x.optString("digest","");
                if(!url.equals(ROOT+tag+"/"+assetName())||!digest.matches("sha256:[a-fA-F0-9]{64}"))throw new IOException("Missing trusted asset checksum");
                r.url=url;r.digest=digest.substring(7).toLowerCase(Locale.US);r.size=x.getLong("size");if(r.size<1||r.size>MAX_APK)throw new IOException("Invalid asset size");return r;
            }return null;
        }finally{c.disconnect();}
    }
    private HttpURLConnection assetConnection(String raw) throws Exception{
        URL u=new URL(raw);
        for(int i=0;i<6;i++){
            String h=u.getHost().toLowerCase(Locale.US);
            if(!"https".equals(u.getProtocol())||u.getUserInfo()!=null||!(h.equals("github.com")||h.endsWith(".githubusercontent.com")))throw new IOException("Unexpected download host");
            HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setConnectTimeout(15000);c.setReadTimeout(25000);c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","JAPZ-Family360-Android");
            int code=c.getResponseCode();
            if(code>=300&&code<400){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new IOException("Redirect missing");u=new URL(u,location);continue;}
            if(code!=200){c.disconnect();throw new IOException("HTTP "+code);}return c;
        }throw new IOException("Too many redirects");
    }
    private void download(Release r){
        if(downloading||!active())return;
        downloading=true;cancelled=false;pending=null;
        progress=new ProgressDialog(a);progress.setTitle("Downloading update");progress.setMessage("Downloading the correct APK for your device…");progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);progress.setMax(100);progress.setCancelable(true);progress.setOnCancelListener(d->cancelled=true);progress.show();
        new Thread(()->{
            File dir=new File(a.getCacheDir(),"updates");File file=new File(dir,"update.apk");
            try{
                if(!dir.exists()&&!dir.mkdirs())throw new IOException("Storage unavailable");
                if(file.exists()&&!file.delete())throw new IOException("Cannot clear old update");
                MessageDigest sha=MessageDigest.getInstance("SHA-256");
                HttpURLConnection c=assetConnection(r.url);
                try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(file)){
                    long count=0;int n;byte[] b=new byte[32768];int last=-1;
                    while((n=in.read(b))!=-1){if(cancelled)throw new InterruptedIOException();count+=n;if(count>r.size||count>MAX_APK)throw new IOException("Unexpected file length");sha.update(b,0,n);out.write(b,0,n);int pct=(int)(count*100/r.size);if(pct!=last){last=pct;final int p=pct;a.runOnUiThread(()->{if(progress!=null)progress.setProgress(p);});}}
                    if(count!=r.size)throw new IOException("Incomplete download");
                }finally{c.disconnect();}
                StringBuilder digest=new StringBuilder();for(byte b:sha.digest())digest.append(String.format(Locale.US,"%02x",b&255));
                if(!r.digest.equals(digest.toString()))throw new IOException("Checksum mismatch");
                verifyApk(file,r.version);
                if(cancelled)throw new InterruptedIOException();
                a.runOnUiThread(()->{finishDownload();if(!active()||cancelled){file.delete();return;}pending=file;new AlertDialog.Builder(a).setTitle("Update ready").setMessage("Download and integrity checks completed. Install the new version now?").setPositiveButton("Install update",(d,i)->install()).setNegativeButton("Later",null).show();});
            }catch(Exception e){
                file.delete();final String message=e.getMessage();
                a.runOnUiThread(()->{finishDownload();if(active()&&!cancelled){new AlertDialog.Builder(a).setTitle("Update not installed").setMessage(message!=null&&message.contains("signing")?"The APK signing key differs from the installed app. A consistent signing key is required for in-place updates. Do not uninstall a linked child app before unlinking it.":"Download or verification failed. Check your internet connection and try again.").setPositiveButton("OK",null).show();}});
            }
        },"apk-download").start();
    }
    private void finishDownload(){downloading=false;if(progress!=null){progress.dismiss();progress=null;}}
    @SuppressWarnings("deprecation")
    private void verifyApk(File file,int expected) throws Exception{
        PackageManager pm=a.getPackageManager();
        PackageInfo archive=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNATURES);
        PackageInfo installed=pm.getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNATURES);
        if(archive==null||!a.getPackageName().equals(archive.packageName)||archive.versionCode!=expected||expected<=BuildConfig.VERSION_CODE)throw new IOException("Wrong APK package or version");
        if(archive.signatures==null||installed.signatures==null||!Arrays.equals(archive.signatures,installed.signatures))throw new IOException("APK signing mismatch");
    }
    void resumeInstall(){if(pending!=null&&pending.exists()){if(a.getPackageManager().canRequestPackageInstalls())install();else status("Installation permission not enabled.");}}
    void install(){
        if(pending==null||!pending.exists())return;
        try{
            PackageInfo archive=a.getPackageManager().getPackageArchiveInfo(pending.getAbsolutePath(),0);
            if(archive==null)throw new IOException("Invalid APK");verifyApk(pending,archive.versionCode);
            if(!a.getPackageManager().canRequestPackageInstalls()){
                new AlertDialog.Builder(a).setTitle("Allow Android installation").setMessage("Android requires you to allow installation from this app before installing the verified APK.").setPositiveButton("Open settings",(d,i)->a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())),91)).setNegativeButton("Cancel",null).show();return;
            }
            Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",pending);
            Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri,"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);a.startActivity(i);
        }catch(Exception e){status("Cannot start installation. Check Android permissions and APK signing.");}
    }
}
