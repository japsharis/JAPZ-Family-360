package com.japz.family360;
import java.util.Calendar;
public final class BedtimeScheduleTest {
 public static void main(String[] args){
  check(!BedtimeSchedule.active(1260,420,1259));check(BedtimeSchedule.active(1260,420,1260));check(BedtimeSchedule.active(1260,420,0));check(BedtimeSchedule.active(1260,420,419));check(!BedtimeSchedule.active(1260,420,420));
  check(BedtimeSchedule.active(600,720,600));check(!BedtimeSchedule.active(600,720,720));check(!BedtimeSchedule.active(600,600,600));check(!BedtimeSchedule.active(-1,420,0));
  Calendar c=Calendar.getInstance();c.clear();c.set(2026,11,31,22,0);String night=BedtimeSchedule.window(c,1260,420);c.set(2027,0,1,5,0);check(night.equals(BedtimeSchedule.window(c,1260,420)));c.set(2027,0,1,7,0);check(BedtimeSchedule.window(c,1260,420).isEmpty());
 }
 static void check(boolean ok){if(!ok)throw new AssertionError("Bedtime schedule failed");}
}
