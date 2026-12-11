package com.japz.family360;
final class UsageDisplay {
    private UsageDisplay(){}
    static Long minutes(boolean live, Long seconds, Long fallback){
        if(live && seconds!=null)return Long.valueOf(Math.max(0L,seconds.longValue())/60L);
        return fallback;
    }
}
