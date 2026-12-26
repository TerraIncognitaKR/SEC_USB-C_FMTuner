package com.terraincognitakr.sec.usbc.fmtuner;

import java.util.Arrays;

/** Conservative basic RDS PS and radio-text decoding (ASCII subset). */
final class RdsDecoder {
    private int pi=-1, ab=-1, version=-1, psMask, rtMask;
    private final char[] ps=new char[8], rt=new char[64];
    String station="",radioText="";
    RdsDecoder(){clear();}
    void clear(){pi=-1;ab=-1;version=-1;psMask=rtMask=0;Arrays.fill(ps,' ');Arrays.fill(rt,' ');station=radioText="";}
    void accept(int[] b){
        if(b==null||b.length!=4)return;
        if(pi!=b[0]){clear();pi=b[0];}
        int group=b[1]>>>12, v=(b[1]>>>11)&1;
        if(group==0){
            int segment=b[1]&3;
            put(ps,segment*2,b[3]);psMask|=1<<segment;
            if(psMask==15)station=new String(ps).trim();
        } else if(group==2){
            int newAb=(b[1]>>>4)&1;
            if(newAb!=ab||v!=version){ab=newAb;version=v;rtMask=0;Arrays.fill(rt,' ');radioText="";}
            int seg=b[1]&15, step=v==0?4:2;
            if(v==0){put(rt,seg*4,b[2]);put(rt,seg*4+2,b[3]);}
            else put(rt,seg*2,b[3]);
            rtMask|=1<<seg;
            int contiguous=0;while(contiguous<16 && (rtMask&(1<<contiguous))!=0)contiguous++;
            String s=new String(rt,0,contiguous*step);
            int end=s.indexOf('\r');radioText=(end>=0?s.substring(0,end):s).trim();
        }
    }
    private static void put(char[] buf,int offset,int word){buf[offset]=ch(word>>>8);buf[offset+1]=ch(word&255);}
    private static char ch(int v){return v==13?'\r':v>=32&&v<=126?(char)v:' ';}
}
