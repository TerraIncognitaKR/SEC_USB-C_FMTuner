package com.terraincognitakr.sec.usbc.fmtuner;
public final class PlaybackPolicyTest {
    static void ok(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        for(boolean android:new boolean[]{false,true})
        for(boolean external:new boolean[]{false,true})
        for(boolean recording:new boolean[]{false,true}){
            ok(PlaybackPolicy.requiresCapture(android,external,recording)==(android||external||recording));
            ok(PlaybackPolicy.restoreAfterRecording(android,external)==(!android&&!external));
            ok(PlaybackPolicy.useMonitorGain(android,external)==(!android&&!external));
            ok(PlaybackPolicy.scanAllowed(android,PlaybackPolicy.requiresCapture(android,external,recording),recording)==(!recording&&(android||!external)));
        }
        System.out.println("PlaybackPolicyTest PASS");
    }
}
