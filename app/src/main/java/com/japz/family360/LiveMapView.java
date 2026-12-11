package com.japz.family360;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.util.LruCache;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
final class LiveMapView extends View {
    private final Paint paint=new Paint(3);
    private final LruCache<String,Bitmap> cache=new LruCache<>(36);
    private final Set<String> loading=new HashSet<>();
    private final Map<String,Long> failures=new HashMap<>();
    private final ExecutorService io=Executors.newFixedThreadPool(2);
    private boolean enabled=false,valid=false,closed=false;
    private int zoom=15;
    private double lat,lon,accuracy;
    LiveMapView(Context c){super(c);setBackgroundColor(0xff242520);}
    void enable(){enabled=true;invalidate();}
    void position(double a,double b,double c){if(!Double.isFinite(a)||!Double.isFinite(b)||Math.abs(a)>90||Math.abs(b)>180)return;lat=a;lon=b;accuracy=Math.max(0,c);valid=true;invalidate();}
    void clearPosition(){if(valid){valid=false;invalidate();}}
    void zoom(int step){zoom=Math.max(3,Math.min(18,zoom+step));invalidate();}
    void close(){closed=true;valid=false;io.shutdownNow();cache.evictAll();}
    double worldX(){return (lon+180)/360*(1<<zoom)*256;}
    double worldY(){double rad=Math.toRadians(Math.max(-85.0511,Math.min(85.0511,lat)));return (1-Math.log(Math.tan(rad)+1/Math.cos(rad))/Math.PI)/2*(1<<zoom)*256;}
    void message(Canvas c,String t){paint.setColor(0xffe4bd65);paint.setTextSize(14*getResources().getDisplayMetrics().scaledDensity);paint.setTextAlign(Paint.Align.CENTER);c.drawText(t,getWidth()/2f,getHeight()/2f,paint);}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);if(closed)return;
        if(!valid){message(c,"Waiting for fresh shared location");return;}if(!enabled){message(c,"Load map to view the position");return;}
        double x=worldX(),y=worldY();int n=1<<zoom;float scale=Math.max(1,getResources().getDisplayMetrics().density*.75f);double left=x-getWidth()/2.0/scale,top=y-getHeight()/2.0/scale;
        int fromX=(int)Math.floor(left/256),fromY=(int)Math.floor(top/256),toX=(int)Math.floor((left+getWidth()/scale)/256),toY=(int)Math.floor((top+getHeight()/scale)/256);
        boolean any=false;
        for(int ty=fromY;ty<=toY;ty++)for(int tx=fromX;tx<=toX;tx++){if(ty<0||ty>=n)continue;int xx=Math.floorMod(tx,n);String key=zoom+"/"+xx+"/"+ty;Bitmap tile=cache.get(key);float sx=(float)((tx*256-left)*scale),sy=(float)((ty*256-top)*scale);
            if(tile==null){load(key);paint.setColor(0xff34372f);c.drawRect(sx,sy,sx+256*scale,sy+256*scale,paint);}else{any=true;c.drawBitmap(tile,null,new RectF(sx,sy,sx+256*scale,sy+256*scale),paint);}}
        if(!any){message(c,failures.isEmpty()?"Loading map tiles…":"Map tiles unavailable • retrying");return;}
        float cx=getWidth()/2f,cy=getHeight()/2f;double mpp=156543.03392*Math.cos(Math.toRadians(Math.max(-85,Math.min(85,lat))))/(1<<zoom);float rad=(float)Math.min(getWidth()/2.0,accuracy/mpp*scale);
        paint.setColor(0x33468bf4);c.drawCircle(cx,cy,Math.max(10,rad),paint);paint.setColor(Color.WHITE);c.drawCircle(cx,cy,15,paint);paint.setColor(0xffd29a31);c.drawCircle(cx,cy,11,paint);
    }
    void load(String key){
        if(closed||!valid||loading.contains(key)||loading.size()>=16)return;Long failed=failures.get(key);if(failed!=null&&System.currentTimeMillis()-failed<60000)return;loading.add(key);
        io.execute(()->{Bitmap result=null;HttpURLConnection connection=null;
            try{
                synchronized(LiveMapView.class){if(android.net.http.HttpResponseCache.getInstalled()==null)android.net.http.HttpResponseCache.install(new File(getContext().getCacheDir(),"osm_tiles_http"),20L*1024*1024);}
                connection=(HttpURLConnection)new URL("https://tile.openstreetmap.org/"+key+".png").openConnection();connection.setConnectTimeout(7000);connection.setReadTimeout(7000);connection.setUseCaches(true);connection.setInstanceFollowRedirects(false);connection.setRequestProperty("User-Agent","JAPZFamily360/12 (+https://github.com/japsharis/JAPZ-Family-360)");
                if(connection.getResponseCode()==200)try(InputStream in=connection.getInputStream()){result=BitmapFactory.decodeStream(in);}
            }catch(Exception ignored){}finally{if(connection!=null)connection.disconnect();}
            final Bitmap bitmap=result;post(()->{loading.remove(key);if(closed)return;if(bitmap!=null){cache.put(key,bitmap);failures.remove(key);}else{if(failures.size()>100)failures.clear();failures.put(key,System.currentTimeMillis());}invalidate();});
        });
    }
}
