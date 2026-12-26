package com.terraincognitakr.sec.usbc.fmtuner;
import java.util.*;
final class StationRules {
    private StationRules(){}
    static Integer next(Map<Integer,String> map,int freq,int band,boolean up){
        TreeSet<Integer> set=new TreeSet<>();
        for(int f:map.keySet())if(Protocol.validFreq(f,band))set.add(f);
        if(set.isEmpty())return null;
        Integer n=up?set.higher(freq):set.lower(freq);
        return n!=null?n:up?set.first():set.last();
    }
    enum ScanStep { CONTINUE, RETRY, COMPLETE }
    static ScanStep scanStep(int hardware,int last,boolean first,int retries,int f){
        if(f>=Protocol.HIGH[hardware]||f<last)return ScanStep.COMPLETE;
        if(f==last&&!first)return retries==0?ScanStep.RETRY:ScanStep.COMPLETE;
        return ScanStep.CONTINUE;
    }
    enum ScanResult { CONTINUE, COMPLETE, FAILED }
    static ScanResult accept(TreeSet<Integer> found,int band,int last,int result,boolean success,int readback){
        if(!success)return ScanResult.COMPLETE;
        if(!Protocol.validFreq(result,band)||result!=readback)return ScanResult.FAILED;
        boolean wrap=found.contains(result)||result<=last;
        found.add(result);
        return wrap||result>=Protocol.HIGH[band]?ScanResult.COMPLETE:ScanResult.CONTINUE;
    }
}
