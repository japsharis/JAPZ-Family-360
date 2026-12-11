package com.japz.family360;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
final class PinStore {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("parent_pin_local",0);}
 static boolean exists(Context c){return prefs(c).contains("hash");}
 static byte[] hash(String pin,byte[] salt)throws Exception{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(pin.toCharArray(),salt,120000,256)).getEncoded();}
 static void set(Context c,String pin)throws Exception{byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);prefs(c).edit().putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP)).putString("hash",Base64.encodeToString(hash(pin,salt),Base64.NO_WRAP)).remove("fails").remove("until").apply();}
 static boolean check(Context c,String pin){SharedPreferences p=prefs(c);long now=System.currentTimeMillis();if(now<p.getLong("until",0)||!pin.matches("[0-9]{6}"))return false;try{boolean ok=MessageDigest.isEqual(hash(pin,Base64.decode(p.getString("salt",""),Base64.DEFAULT)),Base64.decode(p.getString("hash",""),Base64.DEFAULT));if(ok){p.edit().remove("fails").remove("until").apply();return true;}int n=p.getInt("fails",0)+1;p.edit().putInt("fails",n>=5?0:n).putLong("until",n>=5?now+60000:0).apply();}catch(Exception ignored){}return false;}
}
