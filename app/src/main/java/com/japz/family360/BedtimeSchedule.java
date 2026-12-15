package com.japz.family360;
import java.util.Calendar;
final class BedtimeSchedule {
 static boolean active(int start,int end,int minute){
  if(start<0||start>1439||end<0||end>1439||minute<0||minute>1439||start==end)return false;
  return start<end?minute>=start&&minute<end:minute>=start||minute<end;
 }
 static int minute(Calendar c){return c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE);}
 static String window(Calendar c,int start,int end){
  if(!active(start,end,minute(c)))return "";
  Calendar day=(Calendar)c.clone();
  if(start>end&&minute(c)<end)day.add(Calendar.DAY_OF_YEAR,-1);
  return day.get(Calendar.YEAR)+"-"+day.get(Calendar.DAY_OF_YEAR);
 }
}
