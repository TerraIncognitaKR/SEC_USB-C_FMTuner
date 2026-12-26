package com.terraincognitakr.sec.usbc.fmtuner;

/** All calls are serialized on the USB worker; elapsedRealtime milliseconds. */
final class SignalSchedule {
    static final long PERIOD_MS=1000, HOLD_MS=5000, NEVER=Long.MAX_VALUE;
    private boolean live=true;
    private long readAt=NEVER, hideAt=NEVER;
    boolean live(){return live;}
    void reset(){readAt=hideAt=NEVER;}
    void setLive(boolean value,long now,boolean tuned){
        if(live==value)return;
        live=value;reset();
        if(live&&tuned)readAt=now;
    }
    void tuned(long now){hideAt=NEVER;readAt=now;}
    boolean due(long now){return readAt!=NEVER&&now>=readAt;}
    void sampled(long started,long finished){
        readAt=live?Math.max(started+PERIOD_MS,finished):NEVER;
        hideAt=live?NEVER:finished+HOLD_MS;
    }
    boolean expire(long now){if(hideAt==NEVER||now<hideAt)return false;hideAt=NEVER;return true;}
    long deadline(){return Math.min(readAt,hideAt);}
}
