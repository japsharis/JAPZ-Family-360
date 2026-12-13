package com.japz.family360;
public class FamilyCategoriesTest {
 public static void main(String[] args){
   check(FamilyCategories.category(false,false)==0);
   check(FamilyCategories.category(false,true)==1);
   check(FamilyCategories.category(true,true)==2);
   check(FamilyCategories.reached(true,30L,1800000L,true,false));
   check(!FamilyCategories.reached(false,30L,1800000L,true,false));
   check(!FamilyCategories.reached(true,30L,1799999L,true,false));
   check(!FamilyCategories.reached(true,30L,1800000L,false,false));
   check(!FamilyCategories.reached(true,30L,1800000L,true,true));
   check(!FamilyCategories.reached(true,-1L,1800000L,true,false));
   check(!FamilyCategories.reached(true,null,1800000L,true,false));
 }
 static void check(boolean ok){if(!ok)throw new AssertionError("Category policy test failed");}
}
