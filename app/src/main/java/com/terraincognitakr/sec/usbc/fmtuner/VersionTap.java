package com.terraincognitakr.sec.usbc.fmtuner;

/** Five consecutive taps with no gap greater than 500 ms. */
final class VersionTap {
    private long previous;
    private int count;
    boolean tap(long now){
        if(count==0||now<previous||now-previous>500)count=0;
        previous=now;
        if(++count==5){count=0;return true;}
        return false;
    }
}
