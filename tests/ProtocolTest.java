package com.terraincognitakr.sec.usbc.fmtuner;
import java.io.IOException;
public class ProtocolTest {
    static void ok(boolean b){if(!b)throw new AssertionError();}
    static void expectFail(Action a)throws Exception{try{a.run();throw new AssertionError("expected failure");}catch(IOException|IllegalArgumentException expected){}}
    interface Action {void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        int[] calls={0};
        Protocol p=new Protocol((type,req,value,index,data,timeout)->{
            ok(type==0xc0&&timeout==800);calls[0]++;
            if(req==0xa1){ok(value==9&&index==9150&&data.length==1);return 0;}
            if(req==0xa2){ok(value==13&&index==0&&data.length==2);data[0]=(byte)0xbe;data[1]=0x23;return 2;}
            ok(req==0xa3&&value==0&&index==0&&data.length==12);data[0]=1;data[1]=1;data[2]=(byte)0xbe;data[3]=0x23;data[4]=45;return 5;
        });
        p.set(Protocol.CHANNEL,9150);ok(p.get16(Protocol.G_CHANNEL)==9150);
        Protocol.Event e=p.query();ok(e.type==1&&e.success&&e.frequency==9150&&e.strength==45&&calls[0]==3);
        ok(Protocol.parseMhz("91.50")==9150&&Protocol.parseMhz("107.7")==10770);ok(Protocol.mhz(9150).equals("91.50"));
        ok(Protocol.validFreq(10770,0)&&!Protocol.validFreq(10770,1));
        ok(Protocol.clampFreq(7600,0)==8700&&Protocol.clampFreq(10900,0)==10800);
        expectFail(()->new Protocol((t,r,v,i,d,m)->-1).get8(2));
        expectFail(()->new Protocol((t,r,v,i,d,m)->1).get16(13));
        expectFail(()->Protocol.parse(new byte[]{2,0,0}));
        try{Protocol.parseMhz("91.501");throw new AssertionError();}catch(ArithmeticException expected){}
        byte[] rds={2,0,40,0x34,0x12,0,0,0,0,0x42,0x41,0};
        e=Protocol.parse(rds);ok(e.blocks[0]==0x1234&&e.blocks[3]==0x4142&&e.error==0);
        RdsDecoder d=new RdsDecoder();for(int i=0;i<4;i++)d.accept(new int[]{0x1234,i,0,0x4142+i*0x0202});
        ok(d.station.equals("ABCDEFGH"));
        d.accept(new int[]{0x1234,0x2000,0x5445,0x5354});d.accept(new int[]{0x1234,0x2001,0x0d20,0x2020});ok(d.radioText.equals("TEST"));
        d.accept(new int[]{0x4321,0,0,0x4142});ok(d.station.isEmpty()&&d.radioText.isEmpty());
        System.out.println("PASS: SET/GET/QUERY wire fields, short/error responses, tune units and bounds, RDS parsing");
    }
}
