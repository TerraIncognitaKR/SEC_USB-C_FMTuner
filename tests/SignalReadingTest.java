package com.terraincognitakr.sec.usbc.fmtuner;
public final class SignalReadingTest {
    static void eq(int a,int b){if(a!=b)throw new AssertionError(a+" != "+b);}
    static void eq(String a,String b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        SignalReading r=new SignalReading();
        eq(0,r.sample(0,0));eq("GET",r.source());
        r.reset();r.query(31,"TUNE",100);eq(3,r.sample(0,200));eq(31,r.raw());eq("QUERY TUNE",r.source());
        eq(3,r.sample(0,5000));eq(31,r.raw());
        if(!r.diagnostics(5000).contains("last known"))throw new AssertionError("stale source not labelled");
        eq(2,r.sample(24,6000));eq("GET",r.source());
        eq(2,r.sample(39,7000));eq(3,r.sample(39,8000));
        r.query(45,"RDS",8100);eq(4,r.sample(0,9000));eq("QUERY RDS",r.source());
        r.query(0,"RDS",9100);eq(4,r.sample(0,10000));eq(0,r.sample(0,11000));
        r.reset();eq(-1,r.sample(-1,12000));eq("Unavailable",r.source());
        r.query(18,"SEEK",13000);eq(1,r.sample(-1,14000));
        r.reset();eq(0,r.sample(0,15000));eq("GET",r.source());
        System.out.println("SignalReadingTest PASS");
    }
}
