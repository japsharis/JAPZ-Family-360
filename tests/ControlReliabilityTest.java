package com.japz.family360;
public final class ControlReliabilityTest {
 public static void main(String[] args){
  check(ControlReliability.offlineAllowed(true,true,true,true,10000,9000));
  check(!ControlReliability.offlineAllowed(false,true,true,true,10000,9000));
  check(!ControlReliability.offlineAllowed(true,false,true,true,10000,9000));
  check(!ControlReliability.offlineAllowed(true,true,false,true,10000,9000));
  check(!ControlReliability.offlineAllowed(true,true,true,false,10000,9000));
  check(!ControlReliability.offlineAllowed(true,true,true,true,400001,100000));
  check(!ControlReliability.fresh(999,1000,60000));
  check(ControlReliability.fresh(10000,9999,60000));
  check(!ControlReliability.fresh(100000,1000,60000));
 }
 static void check(boolean ok){if(!ok)throw new AssertionError("Reliability check failed");}
}
