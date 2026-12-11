package com.japz.family360;
public final class UsageDisplayTest {
    public static void main(String[] args){
        expect(null,UsageDisplay.minutes(false,null,null));
        expect(null,UsageDisplay.minutes(true,null,null));
        expect(12L,UsageDisplay.minutes(false,null,12L));
        expect(2L,UsageDisplay.minutes(true,125L,null));
        expect(0L,UsageDisplay.minutes(true,0L,null));
        expect(0L,UsageDisplay.minutes(true,-1L,12L));
        expect(6L,UsageDisplay.minutes(true,null,6L));
        System.out.println("UsageDisplay startup regression cases passed.");
    }
    static void expect(Long a,Long b){if(!java.util.Objects.equals(a,b))throw new AssertionError("Expected "+a+" got "+b);}
}
