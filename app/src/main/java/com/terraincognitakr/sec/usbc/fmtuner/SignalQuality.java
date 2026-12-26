package com.terraincognitakr.sec.usbc.fmtuner;

/** UI-only RSSI bands; raw vendor reading is not a calibrated RF measurement. */
final class SignalQuality {
    private int level=-1, pending=-1;
    static int classify(int raw){return raw<0?-1:Math.min(4,raw/10);}
    int level(){return level;}
    void reset(){level=pending=-1;}
    int sample(int raw){
        int target=classify(raw);
        if(target<0){reset();return level;}
        if(level<0||target==pending){level=target;pending=-1;}
        else if(target==level)pending=-1;
        else pending=target;
        return level;
    }
}
