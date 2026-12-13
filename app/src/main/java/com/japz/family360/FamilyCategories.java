package com.japz.family360;
final class FamilyCategories {
    static final int ENTERTAINMENT=0, AVAILABLE=1, BLOCKED=2;
    static int category(boolean blocked,boolean allowed){return blocked?BLOCKED:allowed?AVAILABLE:ENTERTAINMENT;}
    static boolean reached(boolean autoBlock,Long limit,long usedMs,boolean measured,boolean extra){return autoBlock&&measured&&!extra&&limit!=null&&limit>=0&&usedMs>=limit*60000L;}
}
