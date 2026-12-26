package com.terraincognitakr.sec.usbc.fmtuner;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;

/** Versioned, UTF-8 text backup. Frequency is stored in the existing 10 kHz units.
 * Header carries both list counts; rows have type, frequency and escaped name. */
final class StationBackup {
    static final int MAX_BYTES=2*1024*1024, MAX_LIST=4401;
    static final String MAGIC="EO-IC100-STATIONS";
    static final class Data {
        final SortedMap<Integer,String> presets,favorites;
        Data(Map<Integer,String> p,Map<Integer,String> f){
            presets=Collections.unmodifiableSortedMap(new TreeMap<>(p));
            favorites=Collections.unmodifiableSortedMap(new TreeMap<>(f));
        }
    }
    private static IOException invalid(){return new IOException("Invalid or unsupported station backup");}
    private static String escape(String name){
        return name.replace("\\","\\\\").replace("\t","\\t").replace("\n","\\n").replace("\r","\\r");
    }
    private static String unescape(String name)throws IOException{
        StringBuilder out=new StringBuilder();
        for(int i=0;i<name.length();i++){
            char c=name.charAt(i);
            if(c=='\\'){
                if(++i>=name.length())throw invalid();
                switch(name.charAt(i)){
                    case '\\':out.append('\\');break;
                    case 't':out.append('\t');break;
                    case 'n':out.append('\n');break;
                    case 'r':out.append('\r');break;
                    default:throw invalid();
                }
            }else if(c=='\r'||c=='\t'||c=='\n')throw invalid();
            else out.append(c);
        }
        return out.toString();
    }
    private static void rows(StringBuilder s,String type,Map<Integer,String> map)throws IOException{
        if(map.size()>MAX_LIST)throw invalid();
        for(Map.Entry<Integer,String> row:map.entrySet()){
            int f=row.getKey();
            if(f<6400||f>10800||row.getValue()==null)throw invalid();
            s.append(type).append('\t').append(f).append('\t').append(escape(row.getValue())).append('\n');
        }
    }
    static byte[] encode(Data data)throws IOException{
        StringBuilder s=new StringBuilder(MAGIC).append("\t1\t").append(data.presets.size())
            .append('\t').append(data.favorites.size()).append('\n');
        rows(s,"P",data.presets);rows(s,"F",data.favorites);
        s.append("END\n");
        byte[] bytes=s.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_BYTES)throw new IOException("Station backup is too large");
        return bytes;
    }
    static Data decode(InputStream input)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        for(int n;(n=input.read(buffer))!=-1;){
            if(n>MAX_BYTES-out.size())throw new IOException("Station backup is too large");
            out.write(buffer,0,n);
        }
        String content=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(out.toByteArray())).toString();
        if(content.startsWith("\ufeff"))content=content.substring(1);
        String[] lines=content.split("\\r?\\n",-1);
        if(lines.length<2)throw invalid();
        int end=lines.length-1;
        if(lines[end].isEmpty())end--;
        if(end<1||!lines[end].equals("END"))throw invalid();
        String[] head=lines[0].split("\t",-1);
        if(head.length!=4||!head[0].equals(MAGIC)||!head[1].equals("1"))throw invalid();
        int p=count(head[2]),f=count(head[3]);
        if(end!=1+p+f)throw invalid();
        TreeMap<Integer,String> presets=new TreeMap<>(),favorites=new TreeMap<>();
        for(int i=1;i<end;i++){
            String[] row=lines[i].split("\t",-1);
            if(row.length!=3)throw invalid();
            TreeMap<Integer,String> list=row[0].equals("P")?presets:row[0].equals("F")?favorites:null;
            if(list==null)throw invalid();
            int hz=number(row[1]);
            if(hz<6400||hz>10800||list.containsKey(hz))throw invalid();
            list.put(hz,unescape(row[2]));
        }
        if(presets.size()!=p||favorites.size()!=f)throw invalid();
        return new Data(presets,favorites);
    }
    private static int number(String s)throws IOException{
        if(!s.matches("[0-9]{1,5}"))throw invalid();
        try{return Integer.parseInt(s);}catch(NumberFormatException e){throw invalid();}
    }
    private static int count(String s)throws IOException{
        int n=number(s);if(n>MAX_LIST)throw invalid();return n;
    }
}
