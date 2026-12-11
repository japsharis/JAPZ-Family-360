package com.japz.family360;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
final class PinStore {
 static byte[] hash(String pin,byte[] salt)throws Exception{PBEKeySpec spec=new PBEKeySpec(pin.toCharArray(),salt,120000,256);try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}finally{spec.clearPassword();}}
 static Map<String,Object> create(String pin)throws Exception{byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);Map<String,Object> result=new HashMap<>();result.put("salt",Base64.encodeToString(salt,Base64.NO_WRAP));result.put("hash",Base64.encodeToString(hash(pin,salt),Base64.NO_WRAP));return result;}
 static synchronized boolean verify(Context c,String pin,String salt,String verifier,String parent){SharedPreferences p=c.getSharedPreferences("parent_pin_retry",0);long now=System.currentTimeMillis();String k="retry_"+parent;if(now<p.getLong(k+"_until",0)||!pin.matches("[0-9]{6}")||salt==null||verifier==null)return false;try{boolean ok=MessageDigest.isEqual(hash(pin,Base64.decode(salt,Base64.DEFAULT)),Base64.decode(verifier,Base64.DEFAULT));if(ok){p.edit().remove(k+"_fails").remove(k+"_until").apply();return true;}int n=p.getInt(k+"_fails",0)+1;p.edit().putInt(k+"_fails",n>=5?0:n).putLong(k+"_until",n>=5?now+60000:0).apply();}catch(Exception ignored){}return false;}
}
