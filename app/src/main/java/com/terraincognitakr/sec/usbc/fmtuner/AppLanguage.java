package com.terraincognitakr.sec.usbc.fmtuner;

import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** App-only language preference, independent of the tuner and station store. */
final class AppLanguage {
    static final String KEY="app_language", SYSTEM="system", ENGLISH="en", KOREAN="ko";
    private AppLanguage(){}
    static String selected(Context base){
        String value=new RadioStore(base).preferences().getString(KEY,SYSTEM);
        return ENGLISH.equals(value)||KOREAN.equals(value)?value:SYSTEM;
    }
    static Context wrap(Context base,String selected){
        if(SYSTEM.equals(selected))return base;
        Configuration override=new Configuration();
        override.fontScale=0; // inherit font scale, density, night mode and display configuration
        override.setLocale(KOREAN.equals(selected)?Locale.KOREAN:Locale.ENGLISH);
        return base.createConfigurationContext(override);
    }
}
