package com.terraincognitakr.sec.usbc.fmtuner;
import java.io.IOException;
import java.util.*;
public final class TunerDiagnosticsTest {
    static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        List<String> trace=new ArrayList<>();
        final boolean[] failRead={false},failOff={false},failOn={false},rejectOn={false};
        Protocol p=new Protocol((t,r,v,i,d,m)->{
            ok(t==0xc0);
            if(r==0xa1){ok(v==13&&d.length==1);trace.add("mode"+i);d[0]=(byte)(i==1&&rejectOn[0]?1:0);return (i==0&&failOff[0]||i==1&&failOn[0])?-1:1;}
            ok(r==0xa2&&v==16&&i==11&&d.length==2);trace.add("read");
            d[0]=0x15;d[1]=(byte)0xa0;return failRead[0]?1:2;
        });
        TunerDiagnostics td=new TunerDiagnostics(p,ms->trace.add("delay"+ms));
        ok(TunerDiagnostics.rssi(td.read(()->p.readRegister(11)))==21);
        ok(trace.equals(Arrays.asList("mode1","delay20","read","mode0","delay20"))&&!td.needsDisable());
        trace.clear();failRead[0]=true;try{td.read(()->p.readRegister(11));throw new AssertionError();}catch(IOException expected){}
        ok(trace.contains("mode0")&&!td.needsDisable());
        trace.clear();failRead[0]=false;failOff[0]=true;try{td.read(()->p.readRegister(11));throw new AssertionError();}catch(IOException expected){}
        ok(td.needsDisable());failOff[0]=false;td.cleanup();ok(!td.needsDisable());
        trace.clear();failOn[0]=true;try{td.read(()->p.readRegister(11));throw new AssertionError();}catch(IOException expected){}
        ok(!trace.contains("read")&&trace.contains("mode0")&&!td.needsDisable());
        trace.clear();failOn[0]=false;rejectOn[0]=true;
        try{td.read(()->p.readRegister(11));throw new AssertionError();}catch(Protocol.TestModeRejected expected){}
        ok(trace.equals(Arrays.asList("mode1"))&&!td.needsDisable());
        try{new Protocol((t,r,v,i,d,m)->0).testMode(true);throw new AssertionError();}catch(IOException expected){}
        SignalReading reading=new SignalReading();reading.query(45,"TUNE",0);reading.sample(0,1);
        ok(reading.register(0,2)==0&&reading.raw()==0&&reading.source().equals("REGISTER 0x0B"));
        System.out.println("TunerDiagnosticsTest PASS");
    }
}
