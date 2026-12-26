package com.terraincognitakr.sec.usbc.fmtuner;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** Two independently persisted frequency/name lists, keyed in 10 kHz units. */
final class RadioStore {
    static final int MANUAL=0, PRESETS=1, FAVORITES=2;
    static final class Station {
        final int freq; final String name;
        Station(int f,String n){freq=f;name=n==null?"":n;}
    }
    private static final Object LOCK=new Object();
    private final SharedPreferences prefs;
    RadioStore(Context c){prefs=c.getSharedPreferences("radio",Context.MODE_PRIVATE);}
    SharedPreferences preferences(){return prefs;}
    private String key(int mode){return mode==FAVORITES?"favorites_v2":"presets_v2";}
    TreeMap<Integer,String> read(int mode){synchronized(LOCK){
        TreeMap<Integer,String> map=new TreeMap<>();
        try{
            JSONArray a=new JSONArray(prefs.getString(key(mode),"[]"));
            for(int i=0;i<a.length();i++){JSONObject row=a.getJSONObject(i);int f=row.getInt("freq");if(f>=6400&&f<=10800)map.put(f,row.optString("name",""));}
        }catch(JSONException ignored){}
        return map;
    }}
    private static String encodeList(Map<Integer,String> map){
        JSONArray a=new JSONArray();
        for(Map.Entry<Integer,String> e:new TreeMap<>(map).entrySet())try{a.put(new JSONObject().put("freq",e.getKey()).put("name",e.getValue()));}catch(JSONException e1){throw new IllegalArgumentException(e1);}
        return a.toString();
    }
    void write(int mode,Map<Integer,String> map){synchronized(LOCK){
        prefs.edit().putString(key(mode),encodeList(map)).apply();
    }}
    StationBackup.Data backup(){synchronized(LOCK){return new StationBackup.Data(read(PRESETS),read(FAVORITES));}}
    boolean restore(StationBackup.Data data){synchronized(LOCK){
        String previousP=prefs.getString(key(PRESETS),null),previousF=prefs.getString(key(FAVORITES),null);
        String nextP=encodeList(data.presets),nextF=encodeList(data.favorites);
        if(prefs.edit().putString(key(PRESETS),nextP).putString(key(FAVORITES),nextF).commit())return true;
        // SharedPreferences may have changed its in-memory values before a disk failure.
        SharedPreferences.Editor rollback=prefs.edit();
        if(previousP==null)rollback.remove(key(PRESETS));else rollback.putString(key(PRESETS),previousP);
        if(previousF==null)rollback.remove(key(FAVORITES));else rollback.putString(key(FAVORITES),previousF);
        rollback.commit();return false;
    }}
    boolean toggleFavorite(int f,String name){synchronized(LOCK){
        TreeMap<Integer,String> map=read(FAVORITES);boolean added=!map.containsKey(f);
        if(added)map.put(f,name==null?"":name);else map.remove(f);
        write(FAVORITES,map);return added;
    }}
    void rename(int mode,int f,String name){synchronized(LOCK){
        TreeMap<Integer,String> m=read(mode);if(m.containsKey(f)){m.put(f,name.trim());write(mode,m);}
    }}
    void remove(int mode,Collection<Integer> selected){synchronized(LOCK){
        TreeMap<Integer,String> m=read(mode);for(int f:selected)m.remove(f);write(mode,m);
    }}
    void replacePresets(Collection<Integer> found){synchronized(LOCK){
        TreeMap<Integer,String> old=read(PRESETS),next=new TreeMap<>();
        for(int f:found)next.put(f,old.containsKey(f)?old.get(f):"");
        write(PRESETS,next);
    }}
    /** Wrap around selected list, only considering active band. */
    static Integer navigate(Map<Integer,String> map,int freq,int band,boolean up){
        return StationRules.next(map,freq,band,up);
    }
    String nameFor(int mode,int f){
        String n=read(mode==FAVORITES?FAVORITES:PRESETS).get(f);
        if(n==null||n.isEmpty())n=read(FAVORITES).get(f);
        return n==null?"":n;
    }
}
