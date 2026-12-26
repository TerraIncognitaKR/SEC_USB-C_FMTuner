package com.terraincognitakr.sec.usbc.fmtuner;
public final class SignalScheduleTest {
    static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        SignalSchedule s=new SignalSchedule();
        ok(s.live()&&!s.due(100));s.tuned(100);ok(s.due(100));s.sampled(100,150);
        ok(!s.due(1099)&&s.due(1100));ok(!s.expire(10000));
        s.setLive(false,1200,true);ok(!s.due(100000)&&s.deadline()==SignalSchedule.NEVER);
        s.tuned(1300);ok(s.due(1300));s.sampled(1300,1350);
        ok(!s.due(100000)&&!s.expire(6349)&&s.expire(6350)&&!s.expire(7000));
        s.tuned(8000);s.sampled(8000,8050);s.tuned(9000);ok(!s.expire(13050)&&s.due(9000));s.sampled(9000,9050);
        ok(!s.expire(14049)&&s.expire(14050));
        s.setLive(true,15000,true);ok(s.due(15000));s.reset();ok(!s.due(16000));
        s.setLive(false,17000,false);s.setLive(true,18000,false);ok(!s.due(19000));
        System.out.println("SignalScheduleTest PASS");
    }
}
