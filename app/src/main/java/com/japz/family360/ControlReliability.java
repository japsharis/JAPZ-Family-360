package com.japz.family360;
final class ControlReliability {
 static boolean fresh(long now,long stamp,long maxAge){return stamp>0&&now>=stamp&&now-stamp<=maxAge;}
 static boolean offlineAllowed(boolean consent,boolean linked,boolean ready,boolean wasOnline,long now,long disconnectedAt){return consent&&linked&&ready&&wasOnline&&fresh(now,disconnectedAt,300000L);}
}
