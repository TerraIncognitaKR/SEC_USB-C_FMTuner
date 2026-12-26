package com.terraincognitakr.sec.usbc.fmtuner;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class StationBackupTest {
    static void ok(boolean b){if(!b)throw new AssertionError();}
    static StationBackup.Data read(String s)throws IOException{return StationBackup.decode(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)));}
    static void bad(String s)throws Exception{
        try{read(s);throw new AssertionError("accepted invalid input: "+s);}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        TreeMap<Integer,String> p=new TreeMap<>(),f=new TreeMap<>();
        p.put(6400,"");p.put(8910,"한국 FM\t라디오\\hello\n\r");p.put(10800,"Station 🎵");
        f.put(8910,"독립 이름");f.put(10025,"50 kHz");
        StationBackup.Data data=new StationBackup.Data(p,f);
        byte[] encoded=StationBackup.encode(data);
        // Fixture produced using the unmodified v0.4.3 StationBackup encoder.
        byte[] legacy=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tests/fixtures/v0.4.3-stations.tsv"));
        StationBackup.Data imported=StationBackup.decode(new ByteArrayInputStream(legacy));
        ok(imported.presets.equals(p)&&imported.favorites.equals(f));
        ok(Arrays.equals(legacy,encoded));
        StationBackup.Data decoded=StationBackup.decode(new ByteArrayInputStream(encoded));
        ok(decoded.presets.equals(p)&&decoded.favorites.equals(f));
        String t=new String(encoded,StandardCharsets.UTF_8);
        ok(read("\ufeff"+t.replace("\n","\r\n")).presets.equals(p));
        StationBackup.Data empty=read("EO-IC100-STATIONS\t1\t0\t0\nEND\n");
        ok(empty.presets.isEmpty()&&empty.favorites.isEmpty());
        bad(t.replace("\t1\t","\t2\t"));bad(t.replace("END",""));
        bad(t.replace("6400","6399"));bad(t.replace("10800","10801"));
        bad("EO-IC100-STATIONS\t1\t2\t0\nP\t8910\tx\nP\t8910\ty\nEND\n");
        bad("EO-IC100-STATIONS\t1\t1\t0\nP\t8910\tbad\\z\nEND\n");
        bad("EO-IC100-STATIONS\t1\t1\t1\nP\t8910\ta\nP\t8911\tb\nEND\n");
        bad("EO-IC100-STATIONS\t1\t1\t0\nF\t8910\ta\nEND\n");
        try{StationBackup.decode(new ByteArrayInputStream(new byte[StationBackup.MAX_BYTES+1]));throw new AssertionError();}catch(IOException expected){}
        try{StationBackup.decode(new ByteArrayInputStream(new byte[]{(byte)0xff}));throw new AssertionError();}catch(IOException expected){}
        System.out.println("StationBackupTest PASS");
    }
}
