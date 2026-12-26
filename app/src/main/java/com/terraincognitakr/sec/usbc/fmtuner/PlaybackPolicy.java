package com.terraincognitakr.sec.usbc.fmtuner;

/** Mode selection is independent of the currently selected output route. */
final class PlaybackPolicy {
    static final int DIRECT=0, ANDROID=1;
    static boolean requiresCapture(boolean android,boolean external,boolean recording){
        return android||external||recording;
    }
    static boolean restoreAfterRecording(boolean android,boolean external){
        return !requiresCapture(android,external,false);
    }
    static boolean useMonitorGain(boolean android,boolean external){
        return !android&&!external;
    }
    static boolean scanAllowed(boolean android,boolean capture,boolean recording){
        return !recording&&(android||!capture);
    }
}
