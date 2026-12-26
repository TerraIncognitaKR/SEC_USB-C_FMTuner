package com.terraincognitakr.sec.usbc.fmtuner;
public final class CaptureSignalTest {
    static void ok(boolean b){if(!b)throw new AssertionError();}
    static Protocol.Event event(int type,int f,int raw,boolean success){
        Protocol.Event e=new Protocol.Event();e.type=type;e.frequency=f;e.strength=raw;e.success=success;return e;
    }
    public static void main(String[] args){
        CaptureSignal s=new CaptureSignal();
        ok(!s.accept(event(1,8910,22,true),0));
        s.arm(8910,100);
        ok(!s.accept(event(1,9190,20,true),200));
        ok(!s.accept(event(2,8910,20,true),200));
        ok(!s.accept(event(1,8910,20,false),200));
        ok(s.accept(event(1,8910,22,true),300));
        ok(!s.accept(event(1,8910,22,true),4000));
        ok(!s.expire(5299)&&s.expire(5300)&&!s.expire(6000));
        ok(!s.accept(event(1,8910,22,true),6001));
        s.arm(9190,7000);ok(!s.accept(event(1,8910,22,true),7100));
        ok(s.accept(event(0,9190,0,true),7200));ok(s.expire(12200));
        s.arm(8910,20000);ok(s.expire(22500));ok(!s.accept(event(1,8910,20,true),22501));
        s.arm(8910,30000);s.reset();ok(s.deadline()==SignalSchedule.NEVER&&!s.accept(event(1,8910,22,true),30001));
        SignalReading reading=new SignalReading();reading.register(55,0);
        ok(reading.snapshot(22,"TUNE",1)==2&&reading.raw()==22&&reading.source().contains("snapshot"));
        System.out.println("CaptureSignalTest PASS");
    }
}
