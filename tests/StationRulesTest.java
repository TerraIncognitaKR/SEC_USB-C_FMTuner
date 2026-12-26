package com.terraincognitakr.sec.usbc.fmtuner;
import java.util.*;
public class StationRulesTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] a){
        Map<Integer,String> m=new TreeMap<>();m.put(8910,"A");m.put(9390,"B");m.put(10770,"C");m.put(7600,"D");
        check(StationRules.next(m,8910,0,true)==9390);
        check(StationRules.next(m,10770,0,true)==8910);
        check(StationRules.next(m,8910,0,false)==10770);
        check(StationRules.next(m,7600,3,true)==7600);
        check(StationRules.next(m,6500,3,false)==7600);
        check(StationRules.next(Collections.emptyMap(),9150,0,true)==null);
        TreeSet<Integer> found=new TreeSet<>();
        check(StationRules.accept(found,0,8700,8910,true,8910)==StationRules.ScanResult.CONTINUE);
        check(StationRules.accept(found,0,8910,9390,true,9390)==StationRules.ScanResult.CONTINUE);
        check(StationRules.accept(found,0,9390,8910,true,8910)==StationRules.ScanResult.COMPLETE);
        check(found.size()==2);
        check(StationRules.accept(found,0,8910,10770,true,8910)==StationRules.ScanResult.FAILED);
        check(found.size()==2);
        check(StationRules.accept(found,0,8910,7600,true,7600)==StationRules.ScanResult.FAILED);
        check(StationRules.accept(found,0,8910,-1,false,-1)==StationRules.ScanResult.COMPLETE);
        check(Protocol.hardwareBand(Protocol.FULL,6400)==3);
        check(Protocol.hardwareBand(Protocol.FULL,7595)==3);
        check(Protocol.hardwareBand(Protocol.FULL,7600)==1);
        check(Protocol.hardwareBand(Protocol.FULL,8695)==1);
        check(Protocol.hardwareBand(Protocol.FULL,8700)==0);
        check(Protocol.hardwareBand(Protocol.FULL,10800)==0);
        for(int f=6400;f<=10800;f+=5)check(Protocol.validFreq(f,Protocol.hardwareBand(Protocol.FULL,f)));
        check(Protocol.adjacentHardware(3,true)==1&&Protocol.adjacentHardware(1,true)==0&&Protocol.adjacentHardware(0,true)==3);
        check(Protocol.adjacentHardware(0,false)==1&&Protocol.adjacentHardware(1,false)==3);
        check(StationRules.scanStep(0,8700,true,0,8910)==StationRules.ScanStep.CONTINUE);
        check(StationRules.scanStep(0,8910,false,0,8910)==StationRules.ScanStep.RETRY);
        check(StationRules.scanStep(0,8910,false,1,8910)==StationRules.ScanStep.COMPLETE);
        check(StationRules.scanStep(0,8910,false,1,9390)==StationRules.ScanStep.CONTINUE);
        check(StationRules.scanStep(0,9390,false,0,8910)==StationRules.ScanStep.COMPLETE);
        check(StationRules.scanStep(0,10790,false,0,10800)==StationRules.ScanStep.COMPLETE);
        check(Protocol.displayMhz(8910,1).equals("89.1")&&Protocol.displayMhz(8910,2).equals("89.10"));
        System.out.println("PASS: full band mapping, scan duplicate retry, wrap and display rules");
        System.out.println("PASS: preset navigation, active band, wrap, scan deduplication, readback rejection");
    }
}
