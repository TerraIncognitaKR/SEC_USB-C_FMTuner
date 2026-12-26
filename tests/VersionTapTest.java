package com.terraincognitakr.sec.usbc.fmtuner;
public final class VersionTapTest {
    static void ok(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        VersionTap taps=new VersionTap();
        for(int i=0;i<10;i++)ok(taps.tap(i*500)==(i%5==4)); // both toggle directions
        for(int i=0;i<4;i++)ok(!taps.tap(5000+i*100));
        ok(!taps.tap(5801)); // 501 ms gap resets
        for(int i=1;i<=4;i++)ok(taps.tap(5801+i*150)==(i==4));
        System.out.println("VersionTapTest PASS");
    }
}
