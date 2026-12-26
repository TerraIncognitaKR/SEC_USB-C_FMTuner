package com.terraincognitakr.sec.usbc.fmtuner;

/** Select among vendor RSSI reports without replacing a known event value with
 * an uncorroborated constant zero from GET. This is not calibrated RF data. */
final class SignalReading {
    static final long QUERY_FRESH_MS=2500;
    private int query=-1, direct=-1, raw=-1;
    private long queryAt=-1;
    private String queryKind="",source="Unavailable";
    private final SignalQuality quality=new SignalQuality();
    void reset(){query=direct=raw=-1;queryAt=-1;queryKind="";source="Unavailable";quality.reset();}
    void query(int value,String kind,long now){if(value>=0){query=value;queryKind=kind;queryAt=now;}}
    int snapshot(int value,String kind,long now){
        query(value,kind,now);direct=-1;raw=value;source="QUERY "+kind+" (snapshot)";
        quality.reset();return quality.sample(value);
    }
    int register(int value,long now){
        if(!"REGISTER 0x0B".equals(source))quality.reset();
        direct=-1;raw=value;source="REGISTER 0x0B";return quality.sample(value);
    }
    int sample(int value,long now){
        direct=value;
        String nextSource;int selected;
        if(query>=0&&(now-queryAt<=QUERY_FRESH_MS||direct<0||(direct==0&&query>0))){
            selected=query;nextSource="QUERY "+queryKind;
        }else if(direct>=0){selected=direct;nextSource="GET";}
        else{selected=-1;nextSource="Unavailable";}
        // Do not treat a stale cached query as a series of independent measurements.
        if(!source.equals(nextSource)){quality.reset();}
        if(selected!=raw||!source.equals(nextSource)||"GET".equals(nextSource)||queryAt>=0&&now-queryAt<=QUERY_FRESH_MS)quality.sample(selected);
        raw=selected;source=nextSource;return quality.level();
    }
    int raw(){return raw;}
    int level(){return quality.level();}
    String source(){return source;}
    String diagnostics(long now){
        return "RSSI source: "+source+"\nGET value: "+(direct<0?"Unavailable":direct)+"\nQUERY value: "+(query<0?"Unavailable":query+" ("+queryKind+", "+Math.max(0,now-queryAt)/1000+" s ago)")+
            (source.startsWith("QUERY")&&now-queryAt>QUERY_FRESH_MS?"\nRSSI is last known, not a live query sample.":"");
    }
}
