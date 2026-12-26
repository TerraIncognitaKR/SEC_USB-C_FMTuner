package com.terraincognitakr.sec.usbc.fmtuner;

/** Record Mode: strictly one matching tune/seek result per actual tune.
 * Idle QUERY is a cached event, not a periodic RF measurement. */
final class CaptureSignal {
    static final long WAIT_MS=2500;
    private int frequency=-1;
    private long waitUntil=SignalSchedule.NEVER, hideAt=SignalSchedule.NEVER;
    void reset(){frequency=-1;waitUntil=hideAt=SignalSchedule.NEVER;}
    void arm(int freq,long now){reset();frequency=freq;waitUntil=now+WAIT_MS;}
    boolean accept(Protocol.Event event,long now){
        if(waitUntil==SignalSchedule.NEVER||now>waitUntil||event.frequency!=frequency||
            (event.type!=0&&event.type!=1)||!event.success||event.strength<0)return false;
        waitUntil=SignalSchedule.NEVER;hideAt=now+SignalSchedule.HOLD_MS;return true;
    }
    boolean expire(long now){
        if(waitUntil!=SignalSchedule.NEVER&&now>=waitUntil){waitUntil=SignalSchedule.NEVER;return true;}
        if(hideAt!=SignalSchedule.NEVER&&now>=hideAt){hideAt=SignalSchedule.NEVER;return true;}
        return false;
    }
    long deadline(){return Math.min(waitUntil,hideAt);}
}
