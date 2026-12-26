package com.terraincognitakr.sec.usbc.fmtuner;

import java.io.IOException;
import java.util.Locale;

/** Original implementation of the observed EO-IC100 vendor protocol.
 * Reference: https://github.com/kjy00302/eo-ic100_radio (besfm.py).
 * The SET request is intentionally IN; its argument travels in wIndex.
 */
final class Protocol {
    static final int REQ_TYPE=0xC0, SET=0xA1, GET=0xA2, QUERY=0xA3;
    static final int POWER=0, BAND=1, SPACING=3, MUTE=4, VOLUME=5, MONO=6,
        SEEK=7, SEEK_STOP=8, CHANNEL=9, RDS=10, TEST_MODE=13, RECORD=14;
    static final int G_POWER=2,G_BAND=3,G_RSSI=4,G_SPACING=5,G_MUTE=6,
        G_MONO=7,G_VOLUME=8,G_RDS=10,G_CHANNEL=13,G_REGISTER=16,G_RECORD=17,G_VERSION=18;
    static final int FULL=4;
    static final int[] LOW={8700,7600,7600,6400,6400}, HIGH={10800,10700,9100,7600,10800};
    static final int[] FULL_ORDER={3,1,0};
    static int hardwareBand(int band,int f){return band!=FULL?band:f<7600?3:f<8700?1:0;}
    static int segmentLow(int hw){return LOW[hw];}
    static int segmentHigh(int hw){return hw==3?7599:hw==1?8699:HIGH[hw];}
    static int adjacentHardware(int hw,boolean up){int i=hw==3?0:hw==1?1:2;return FULL_ORDER[(i+(up?1:2))%3];}
    static String displayMhz(int f,int spacing){return spacing==2?mhz(f):displayMhz(f);}
    static String displayMhz(int f){return f%10==0?String.format(Locale.US,"%d.%d",f/100,(f%100)/10):mhz(f);}
    static final int[] STEP={20,10,5};
    interface Link {
        int transfer(int type,int request,int value,int index,byte[] data,int timeout) throws IOException;
    }
    private final Link link;
    Protocol(Link link){this.link=link;}
    private byte[] request(int req,int value,int index,int length,int minimum) throws IOException {
        byte[] data=new byte[length];
        int n=link.transfer(REQ_TYPE,req,value,index,data,800);
        if(n<minimum||n>length) throw new IOException(String.format(Locale.US,"USB %02X/%04X/%04X: returned %d, expected %d..%d",req,value,index,n,minimum,length));
        return java.util.Arrays.copyOf(data,n);
    }
    void set(int command,int argument) throws IOException {
        if(argument<0 || argument>65535) throw new IllegalArgumentException("invalid wIndex");
        request(SET,command,argument,1,0);
    }
    static final class TestModeRejected extends IOException {
        private static final long serialVersionUID=1L;
        TestModeRejected(int status){super("Test Mode rejected: status="+status);}
    }
    void testMode(boolean enabled) throws IOException {
        byte[] reply=request(SET,TEST_MODE,enabled?1:0,1,1);
        if(u8(reply[0])!=0)throw new TestModeRejected(u8(reply[0]));
    }
    byte[] readRegister(int address) throws IOException {
        if(address<0||address>0xffff)throw new IllegalArgumentException("invalid register");
        return request(GET,G_REGISTER,address,2,2);
    }
    byte[] get(int command) throws IOException {return request(GET,command,0,2,1);}
    int get8(int command) throws IOException {return u8(get(command)[0]);}
    int get16(int command) throws IOException {byte[] data=get(command);if(data.length!=2)throw new IOException("16-bit GET response truncated");return le16(data,0);}
    Event query() throws IOException {return parse(request(QUERY,0,0,12,1));}
    static int u8(byte b){return b&255;}
    static int le16(byte[] d,int i){return u8(d[i])|(u8(d[i+1])<<8);}
    static boolean validFreq(int f,int band){return band>=0&&band<LOW.length&&f>=LOW[band]&&f<=HIGH[band];}
    static int clampFreq(int f,int band){return Math.max(LOW[band],Math.min(HIGH[band],f));}
    static String mhz(int f){return String.format(Locale.US,"%d.%02d",f/100,f%100);}
    static int parseMhz(String text){
        return new java.math.BigDecimal(text.trim()).movePointRight(2).intValueExact();
    }
    static String hex(byte[] d){
        StringBuilder s=new StringBuilder();
        for(byte b:d){if(s.length()>0)s.append(' ');s.append(String.format(Locale.US,"%02X",u8(b)));}
        return s.toString();
    }
    static final class Event {
        int type, frequency=-1, strength=-1,error=-1;
        boolean success;
        int[] blocks;
        String raw;
    }
    static Event parse(byte[] d){
        if(d.length<1||d.length>12)throw new IllegalArgumentException("QUERY length");
        Event e=new Event();e.type=u8(d[0]);e.raw=hex(d);
        if(e.type==0||e.type==1){if(d.length<5)throw new IllegalArgumentException("Tune/seek QUERY truncated");e.success=d[1]!=0;e.frequency=le16(d,2);e.strength=u8(d[4]);}
        else if(e.type==2){if(d.length<11)throw new IllegalArgumentException("RDS QUERY truncated");e.error=u8(d[1]);e.strength=u8(d[2]);e.blocks=new int[4];
            for(int i=0;i<4;i++)e.blocks[i]=le16(d,3+2*i);
        }
        return e;
    }
}
