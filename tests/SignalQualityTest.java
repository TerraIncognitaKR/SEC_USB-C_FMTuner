package com.terraincognitakr.sec.usbc.fmtuner;
public final class SignalQualityTest {
    private static void eq(int expected,int actual){if(expected!=actual)throw new AssertionError(expected+" != "+actual);}
    public static void main(String[] args){
        int[] raw={-1,0,9,10,19,20,29,30,39,40,255};
        int[] levels={-1,0,0,1,1,2,2,3,3,4,4};
        for(int i=0;i<raw.length;i++)eq(levels[i],SignalQuality.classify(raw[i]));
        SignalQuality q=new SignalQuality();
        eq(2,q.sample(29));eq(2,q.sample(30));eq(2,q.sample(29));eq(2,q.sample(30));eq(3,q.sample(30));
        eq(-1,q.sample(-1));eq(4,q.sample(45));q.reset();eq(-1,q.level());eq(0,q.sample(5));
        System.out.println("SignalQualityTest PASS");
    }
}
