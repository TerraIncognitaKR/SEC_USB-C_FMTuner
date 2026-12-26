package com.terraincognitakr.sec.usbc.fmtuner;

import android.app.AlertDialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.hardware.usb.*;
import android.os.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.*;
import java.util.Locale;
import java.io.*;
import android.net.Uri;

/** AndroidX owns the preference hierarchy and dialogs; the service owns USB state. */
public final class SettingsActivity extends AppCompatActivity {
    private static final int CONTAINER=0x1020304;
    private static final String GITHUB_URL="https://github.com/TerraIncognitaKR/SEC_USB-C_FMTuner";
    @Override protected void attachBaseContext(Context base){
        super.attachBaseContext(AppLanguage.wrap(base,AppLanguage.selected(base)));
    }
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(color(android.R.attr.colorBackground));
        ImageButton back=new ImageButton(this);back.setImageResource(R.drawable.ic_back);back.setImageTintList(ColorStateList.valueOf(color(android.R.attr.textColorPrimary)));back.setContentDescription(getString(R.string.back));
        TypedValue selectable=new TypedValue();getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless,selectable,true);back.setBackgroundResource(selectable.resourceId);back.setOnClickListener(v->finish());page.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView title=new TextView(this);title.setText(R.string.settings);title.setTextSize(32);title.setPadding(dp(20),dp(getResources().getConfiguration().screenHeightDp<450?0:24),dp(20),dp(12));page.addView(title,new LinearLayout.LayoutParams(-1,-2));
        FrameLayout frame=new FrameLayout(this);frame.setId(CONTAINER);page.addView(frame,new LinearLayout.LayoutParams(-1,0,1));setContentView(page);
        if(state==null)getSupportFragmentManager().beginTransaction().replace(CONTAINER,new Preferences()).commit();
    }
    private int color(int attr){android.content.res.TypedArray a=obtainStyledAttributes(new int[]{attr});try{return a.getColor(0,0xff808080);}finally{a.recycle();}}
    public static final class Preferences extends PreferenceFragmentCompat {
        private SharedPreferences prefs;
        private static final int EXPORT_STATIONS=501, IMPORT_STATIONS=502;
        private boolean backupBusy;
        private final VersionTap versionTap=new VersionTap();
        private static final int PLAYBACK_PERMISSION=503;
        private final BroadcastReceiver receiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(RadioService.state.exit&&isAdded())requireActivity().finish();else refresh();}};
        private final SharedPreferences.OnSharedPreferenceChangeListener change=(p,k)->{if(isAdded())requireActivity().runOnUiThread(this::refresh);};
        @Override public void onCreatePreferences(Bundle state,String root){
            prefs=new RadioStore(requireContext()).preferences();setPreferencesFromResource(R.xml.preferences,root);
            ListPreference language=findPreference(AppLanguage.KEY);
            language.setEntries(new String[]{getString(R.string.language_system),getString(R.string.language_english),getString(R.string.language_korean)});
            language.setEntryValues(new String[]{AppLanguage.SYSTEM,AppLanguage.ENGLISH,AppLanguage.KOREAN});
            language.setValue(AppLanguage.selected(requireContext()));
            language.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            language.setOnPreferenceChangeListener((p,v)->{
                String selected=String.valueOf(v);
                if(!selected.equals(AppLanguage.selected(requireContext()))){
                    prefs.edit().putString(AppLanguage.KEY,selected).apply();
                    requireActivity().recreate();
                }
                return false;
            });
            ListPreference playback=findPreference("playback_mode");
            playback.setEntries(new String[]{getString(R.string.playback_direct),getString(R.string.playback_android)});
            playback.setEntryValues(new String[]{"0","1"});
            playback.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            playback.setOnPreferenceChangeListener((p,v)->{
                int n=Integer.parseInt(String.valueOf(v));
                if(n==1&&requireContext().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                    requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},PLAYBACK_PERMISSION);
                }else selectPlayback(n);
                return false;
            });
            findPreference("version").setOnPreferenceClickListener(p->{
                if(versionTap.tap(SystemClock.elapsedRealtime())){
                    boolean enabled=!prefs.getBoolean("developer_options",false);
                    prefs.edit().putBoolean("developer_options",enabled).apply();
                    refresh();Toast.makeText(requireContext(),enabled?R.string.developer_enabled:R.string.developer_disabled,Toast.LENGTH_SHORT).show();
                }
                return true;
            });
            findPreference("github").setOnPreferenceClickListener(p->{
                new AlertDialog.Builder(requireContext()).setTitle(R.string.github_confirm_title)
                    .setMessage(getString(R.string.github_confirm_message,GITHUB_URL))
                    .setNegativeButton(R.string.cancel,null)
                    .setPositiveButton(R.string.github_open,(dialog,which)->{
                        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(GITHUB_URL)));}
                        catch(ActivityNotFoundException e){Toast.makeText(requireContext(),R.string.github_unavailable,Toast.LENGTH_SHORT).show();}
                    }).show();
                return true;
            });
            int[] rates={64,96,128,192,256,320};String[] labels=new String[rates.length],values=new String[rates.length];for(int i=0;i<rates.length;i++){labels[i]=getString(R.string.quality_value,rates[i]);values[i]=""+rates[i];}
            setup("bitrate",labels,values,null);
            setup("standard",new String[]{getString(R.string.standard),getString(R.string.independent)},new String[]{"0","1"},RadioService.MEDIA);
            setup("band",getResources().getStringArray(R.array.band_names),new String[]{"0","1","2","3","4"},RadioService.BAND);
            setup("spacing",getResources().getStringArray(R.array.spacing_names),new String[]{"0","1","2"},RadioService.SPACING);
            setup("monitor_db",new String[]{"0 dB","−3 dB","−6 dB","−9 dB","−12 dB","−18 dB"},new String[]{"0","-3","-6","-9","-12","-18"},null);
            SwitchPreferenceCompat mono=findPreference("mono");mono.setOnPreferenceChangeListener((p,v)->{if(RadioService.state.session){dispatch(RadioService.MONO,(Boolean)v?1:0);return false;}prefs.edit().putBoolean("mono",(Boolean)v).apply();return true;});
            SwitchPreferenceCompat live=findPreference("live_rssi");
            live.setOnPreferenceChangeListener((pref,v)->{
                if(RadioService.state.session){dispatch(RadioService.LIVE_RSSI,(Boolean)v?1:0);return false;}
                prefs.edit().putBoolean("live_rssi",(Boolean)v).apply();return true;
            });
            Preference dump=findPreference("fm_register_dump");
            dump.setOnPreferenceClickListener(pref->{dispatch(RadioService.DUMP_REGISTERS,0);Toast.makeText(requireContext(),R.string.register_dump_requested,Toast.LENGTH_SHORT).show();return true;});
            findPreference("export_stations").setOnPreferenceClickListener(pref->{pickBackup(true);return true;});
            findPreference("import_stations").setOnPreferenceClickListener(pref->{pickBackup(false);return true;});
            Preference logs=findPreference("usb_log");logs.setOnPreferenceClickListener(p->{showLogs();return true;});
            try{findPreference("version").setSummary(requireContext().getPackageManager().getPackageInfo(requireContext().getPackageName(),0).versionName);}catch(Exception ignored){}
            for(String k:new String[]{AppLanguage.KEY,"playback_mode","github","bitrate","standard","mono","band","spacing","monitor_db","live_rssi","usb_log","fm_register_dump","export_stations","import_stations"}){Preference pref=findPreference(k);if(pref.getIcon()!=null){android.graphics.drawable.Drawable icon=pref.getIcon().mutate();android.content.res.TypedArray a=requireContext().obtainStyledAttributes(new int[]{android.R.attr.textColorSecondary});try{icon.setTint(a.getColor(0,0xff808080));}finally{a.recycle();}pref.setIcon(icon);}}
            refresh();
        }
        @Override public void onViewCreated(View view,Bundle saved){super.onViewCreated(view,saved);setDivider(null);setDividerHeight(0);getListView().setClipToPadding(false);
            int background=((SettingsActivity)requireActivity()).color(android.R.attr.colorBackground);
            view.setBackgroundColor(background);getListView().setBackgroundColor(background);}
        private void setup(String key,String[] entries,String[] vals,String command){ListPreference l=findPreference(key);l.setEntries(entries);l.setEntryValues(vals);l.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());l.setOnPreferenceChangeListener((p,v)->{int n=Integer.parseInt(String.valueOf(v));if(command!=null&&RadioService.state.session){dispatch(command,n);return false;}if(key.equals("standard"))prefs.edit().putBoolean(key,n==0).apply();else prefs.edit().putInt(key,n).apply();if(key.equals("monitor_db")&&RadioService.state.power)dispatch(RadioService.REFRESH,0);return true;});}
        private void selectPlayback(int n){
            if(RadioService.state.session)dispatch(RadioService.PLAYBACK,n);
            else prefs.edit().putInt("playback_mode",n).apply();
            refresh();
        }
        @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
            super.onRequestPermissionsResult(request,permissions,grants);
            if(request==PLAYBACK_PERMISSION&&isAdded()){
                if(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)selectPlayback(1);
                else Toast.makeText(requireContext(),R.string.capture_permission,Toast.LENGTH_SHORT).show();
            }
        }
        private void dispatch(String action,int value){Context c=requireContext();try{c.startService(new Intent(c,RadioService.class).setAction(action).putExtra(RadioService.VALUE,value));}catch(RuntimeException e){RadioService.log("Settings dispatch: "+e);Toast.makeText(c,R.string.service_failed,Toast.LENGTH_SHORT).show();}}
        private void setValue(String k,int value){ListPreference p=findPreference(k);if(!String.valueOf(value).equals(p.getValue()))p.setValue(String.valueOf(value));}
        private void refresh(){if(!isAdded()||getPreferenceScreen()==null)return;
            setValue("playback_mode",prefs.getInt("playback_mode",0));
            findPreference("developer_options").setVisible(prefs.getBoolean("developer_options",false));
            setValue("bitrate",prefs.getInt("bitrate",192));setValue("standard",prefs.getBoolean("standard",true)?0:1);setValue("band",prefs.getInt("band",0));setValue("spacing",prefs.getInt("spacing",1));setValue("monitor_db",prefs.getInt("monitor_db",-6));
            SwitchPreferenceCompat sw=findPreference("mono");sw.setChecked(prefs.getBoolean("mono",false));RadioService.State s=RadioService.state;boolean free=!s.busy&&!s.scanning&&!s.seeking&&!s.recording;
            for(String k:new String[]{"band","spacing","mono","bitrate","playback_mode"})findPreference(k).setEnabled(free);
            findPreference("monitor_db").setEnabled(prefs.getInt("playback_mode",0)==0);
            SwitchPreferenceCompat live=findPreference("live_rssi");live.setChecked(prefs.getBoolean("live_rssi",true));
            boolean direct=prefs.getInt("playback_mode",0)==0;live.setEnabled(direct);live.setSummary(direct?R.string.live_rssi_desc:R.string.android_audio_rssi);
            findPreference("fm_register_dump").setEnabled(s.power&&free&&!s.capturing);
            findPreference(AppLanguage.KEY).setEnabled(!backupBusy);
            findPreference("export_stations").setEnabled(!backupBusy&&!s.scanning);
            findPreference("import_stations").setEnabled(!backupBusy&&!s.scanning);
        }
        @Override public void onStart(){super.onStart();prefs.registerOnSharedPreferenceChangeListener(change);Context c=requireContext();IntentFilter filter=new IntentFilter(RadioService.STATE);if(Build.VERSION.SDK_INT>=33)c.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);else c.registerReceiver(receiver,filter);refresh();}
        @Override public void onStop(){prefs.unregisterOnSharedPreferenceChangeListener(change);requireContext().unregisterReceiver(receiver);super.onStop();}
        private void pickBackup(boolean export){
            if(backupBusy||RadioService.state.scanning)return;
            Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(export?"text/tab-separated-values":"*/*");
            if(export)intent.putExtra(Intent.EXTRA_TITLE,"FM-stations-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new java.util.Date())+".tsv");
            try{startActivityForResult(intent,export?EXPORT_STATIONS:IMPORT_STATIONS);}
            catch(Exception e){backupError(e);}
        }
        private void backupError(Exception e){
            if(!isAdded())return;
            RadioService.log("Station backup: "+e);
            new AlertDialog.Builder(requireContext()).setTitle(R.string.station_backup_error)
                .setMessage(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage())
                .setPositiveButton(R.string.ok,null).show();
        }
        @Override public void onActivityResult(int request,int result,Intent data){
            super.onActivityResult(request,result,data);
            if((request!=EXPORT_STATIONS&&request!=IMPORT_STATIONS)||result!=android.app.Activity.RESULT_OK||data==null||data.getData()==null||!isAdded())return;
            Uri uri=data.getData();
            Context context=requireContext().getApplicationContext();
            Handler main=new Handler(Looper.getMainLooper());
            backupBusy=true;refresh();
            new Thread(()->{
                try{
                    RadioStore store=new RadioStore(context);
                    if(request==EXPORT_STATIONS){
                        byte[] bytes=StationBackup.encode(store.backup());
                        try(OutputStream out=context.getContentResolver().openOutputStream(uri,"wt")){
                            if(out==null)throw new IOException("Cannot open destination");
                            out.write(bytes);out.flush();
                        }
                        main.post(()->{backupBusy=false;if(isAdded()){refresh();Toast.makeText(requireContext(),R.string.station_exported,Toast.LENGTH_SHORT).show();}});
                    }else{
                        StationBackup.Data parsed;
                        try(InputStream in=context.getContentResolver().openInputStream(uri)){
                            if(in==null)throw new IOException("Cannot open backup");
                            parsed=StationBackup.decode(in);
                        }
                        main.post(()->{backupBusy=false;if(isAdded()){refresh();confirmImport(parsed);}});
                    }
                }catch(Exception e){main.post(()->{backupBusy=false;if(isAdded()){refresh();backupError(e);}});}
            },"fm-station-backup").start();
        }
        private void confirmImport(StationBackup.Data data){
            if(RadioService.state.scanning){backupError(new IOException(getString(R.string.busy)));return;}
            new AlertDialog.Builder(requireContext()).setTitle(R.string.station_import_confirm)
                .setMessage(getString(R.string.station_import_desc,data.presets.size(),data.favorites.size()))
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.station_import_action,(d,w)->{
                    if(RadioService.state.scanning){backupError(new IOException(getString(R.string.busy)));return;}
                    try{
                        if(!new RadioStore(requireContext()).restore(data))throw new IOException("Failed to persist station lists");
                        if(RadioService.state.session)dispatch(RadioService.LIST,0);
                        Toast.makeText(requireContext(),R.string.station_imported,Toast.LENGTH_SHORT).show();
                    }catch(Exception e){backupError(e);}
                }).show();
        }
        private void showLogs(){Context c=requireContext();UsbManager m=(UsbManager)c.getSystemService(Context.USB_SERVICE);StringBuilder b=new StringBuilder();for(UsbDevice d:m.getDeviceList().values())if(RadioService.supported(d)){b.append("Manufacturer: ").append(d.getManufacturerName()).append("\nProduct: ").append(d.getProductName()).append(String.format(Locale.US,"\nVendor ID: 0x%04X\nProduct ID: 0x%04X\nUSB permission: %s\n\n",d.getVendorId(),d.getProductId(),m.hasPermission(d)));}if(b.length()==0)b.append("No supported USB headset attached.\n\n");b.append("Connection: ").append(RadioService.state.connected?"Open":"Closed").append("\n").append("RSSI (raw): ").append(RadioService.state.strength<0?"Unavailable":String.valueOf(RadioService.state.strength)).append("\n").append(RadioService.signalDiagnostics).append("\n\n").append(RadioService.registerDump).append("\n\n").append(RadioService.logs());String value=b.toString();TextView message=new TextView(c);message.setText(value);message.setTextIsSelectable(true);message.setTypeface(android.graphics.Typeface.MONOSPACE);int pad=Math.round(12*c.getResources().getDisplayMetrics().density);message.setPadding(pad,pad,pad,pad);ScrollView scroll=new ScrollView(c);scroll.addView(message);
            new AlertDialog.Builder(c).setTitle(R.string.usb_log).setView(scroll).setPositiveButton(R.string.copy,(d,w)->((android.content.ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(getString(R.string.usb_log),value))).setNeutralButton(R.string.share,(d,w)->startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,value),getString(R.string.usb_log)))).setNegativeButton(R.string.close,null).show();}
    }
}
