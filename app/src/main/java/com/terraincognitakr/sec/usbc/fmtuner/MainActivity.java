package com.terraincognitakr.sec.usbc.fmtuner;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.*;
import android.media.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final String PERMISSION=RadioService.BASE+"USB_PERMISSION";
    private UsbManager manager;private AudioManager audio;private RadioStore store;private SharedPreferences prefs;
    private LinearLayout root,body,list,volumePanel,editBar;
    private TextView frequency,status,station,volumeText,selectedLabel,deviceText;
    private ImageButton power,scan,record,star,previous,next,rds,mute,rename,delete;
    private Button manual,presets,favorites;
    private boolean wide,landscape;
    private SignalIndicator signal;
    private SeekBar volume;private Ruler ruler;private int mode;private boolean editing,pendingPermission,pendingStart,volDrag,updating,night;
    private int pendingCapture=-2,pendingRecord=0;
    private int bg,panel,control,ink,dim,accent,accentInk,line;
    private String listKey="";
    private final Set<Integer> selected=new TreeSet<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            String a=i.getAction();
            if(PERMISSION.equals(a)){
                pendingPermission=false;UsbDevice d=i.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                boolean extra=i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED,false);
                boolean actual=d!=null&&manager.hasPermission(d);
                RadioService.log("USB permission callback extra="+extra+" hasPermission="+actual+" device="+(d==null?"null":d.getDeviceName()));
                if(actual&&RadioService.supported(d))startRadio(d);
                else{render();permissionHelp();}
            }else if(RadioService.STATE.equals(a)){
                pendingStart=false;RadioService.State s=RadioService.state;if(s.exit){finish();return;}render();
            }else{pendingPermission=false;render();}
        }
    };
    private String activityLanguage;
    @Override protected void attachBaseContext(Context base){
        activityLanguage=AppLanguage.selected(base);
        super.attachBaseContext(AppLanguage.wrap(base,activityLanguage));
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);manager=(UsbManager)getSystemService(USB_SERVICE);audio=(AudioManager)getSystemService(AUDIO_SERVICE);store=new RadioStore(this);prefs=store.preferences();
        mode=Math.max(0,Math.min(2,prefs.getInt("tune_mode",0)));setVolumeControlStream(AudioManager.STREAM_MUSIC);palette();buildMain();
        IntentFilter f=new IntentFilter();f.addAction(PERMISSION);f.addAction(RadioService.STATE);f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,f,RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,f);render();
    }
    @Override protected void onResume(){super.onResume();if(!activityLanguage.equals(AppLanguage.selected(this))){recreate();return;}render();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);palette();buildMain();render();}
    @Override protected void onDestroy(){try{unregisterReceiver(receiver);}catch(Exception ignored){}handler.removeCallbacksAndMessages(null);super.onDestroy();}
    @Override public void onBackPressed(){if(editing){editing=false;selected.clear();render();}else super.onBackPressed();}
    private String t(int res,Object... args){return args.length==0?getString(res):getString(res,args);}
    private int sp(float x){return Math.round(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,x,getResources().getDisplayMetrics()));}
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private int sysColor(String name,int fallback){if(Build.VERSION.SDK_INT<31)return fallback;int id=getResources().getIdentifier(name,"color","android");return id==0?fallback:getColor(id);}
    private void palette(){
        night=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=sysColor(night?"system_neutral1_900":"system_neutral1_10",night?0xff16151b:0xfff8f6fc);
        panel=sysColor(night?"system_neutral1_800":"system_neutral1_50",night?0xff25242d:0xfff0edf5);
        control=sysColor(night?"system_neutral2_700":"system_neutral2_100",night?0xff3c3947:0xffe8e1ee);
        ink=sysColor(night?"system_neutral1_50":"system_neutral1_900",night?0xfff4eef9:0xff211d29);
        dim=sysColor(night?"system_neutral2_200":"system_neutral2_700",night?0xffcbc4d3:0xff645e6b);
        accent=sysColor(night?"system_accent1_200":"system_accent1_600",night?0xffd2bdf5:0xff69558d);
        accentInk=night?0xff241735:Color.WHITE;line=sysColor(night?"system_neutral2_700":"system_neutral2_200",night?0xff494551:0xffd5cdda);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(night?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
    }
    private GradientDrawable shape(int c,int r){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(r));return d;}
    private TextView text(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);return v;}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private void add(LinearLayout p,View v,int gap){LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.topMargin=dp(gap);p.addView(v,l);}
    private void cell(LinearLayout r,View v,float weight){LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,-2,weight);l.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(v,l);}
    private Button button(String s,Runnable cb){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(ink);b.setTextSize(14);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setSingleLine(true);b.setEllipsize(android.text.TextUtils.TruncateAt.END);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(5),dp(8),dp(5),dp(8));b.setBackground(shape(control,15));b.setOnClickListener(v->cb.run());return b;}
    private ImageButton icon(int drawable,String label,Runnable cb){ImageButton b=new ImageButton(this);b.setImageResource(drawable);b.setColorFilter(ink);b.setBackground(ripple(Color.TRANSPARENT));b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);b.setContentDescription(label);if(Build.VERSION.SDK_INT>=26)b.setTooltipText(label);b.setPadding(dp(11),dp(11),dp(11),dp(11));b.setOnClickListener(v->cb.run());return b;}
    private android.graphics.drawable.Drawable ripple(int color){return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33888888),shape(color,20),shape(Color.WHITE,20));}
    private void iconState(ImageButton b,boolean active){b.setBackground(ripple(active?control:Color.TRANSPARENT));b.setColorFilter(active?accent:ink);}
    private void fixedIcon(LinearLayout r,ImageButton b,int size){r.addView(b,new LinearLayout.LayoutParams(dp(size),dp(48)));}
    private void enabled(View v,boolean e){v.setEnabled(e);v.setAlpha(e?1f:.4f);}
    private void active(Button b,boolean on){b.setBackground(shape(on?accent:control,15));b.setTextColor(on?accentInk:ink);}
    private LinearLayout card(LinearLayout p){LinearLayout v=col();v.setBackground(shape(panel,24));v.setPadding(dp(15),dp(13),dp(15),dp(13));add(p,v,12);return v;}
    private ImageButton overflowButton(){
        ImageButton b=icon(R.drawable.ic_overflow,t(R.string.menu),()->{});b.setOnClickListener(this::menu);return b;
    }
    private void page(String title){
        Configuration c=getResources().getConfiguration();
        landscape=c.orientation==Configuration.ORIENTATION_LANDSCAPE;
        wide=c.screenWidthDp>=600&&(landscape||c.screenWidthDp>=840);
        root=col();root.setBackgroundColor(bg);root.setPadding(dp(12),dp(4),dp(12),dp(6));setContentView(root);
        if(!landscape){
            LinearLayout bar=row();TextView h=text(title,22,ink);h.setMaxLines(1);h.setEllipsize(android.text.TextUtils.TruncateAt.END);h.setTypeface(Typeface.DEFAULT,Typeface.NORMAL);cell(bar,h,1);
            fixedIcon(bar,overflowButton(),48);add(root,bar,0);
        }
        body=col();body.setPadding(dp(2),0,dp(2),dp(4));
    }
    private ScrollView scrolling(LinearLayout content){ScrollView sc=new ScrollView(this);sc.setFillViewport(false);sc.addView(content,new ScrollView.LayoutParams(-1,-2));return sc;}
    private void buildMain(){
        listKey="";page(t(R.string.short_name));
        LinearLayout right=wide?col():body;
        if(wide){
            LinearLayout columns=row();columns.setGravity(Gravity.TOP);
            ScrollView leftScroll=scrolling(body);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1.1f);lp.rightMargin=dp(8);
            columns.addView(leftScroll,lp);columns.addView(right,new LinearLayout.LayoutParams(0,-1,1));
            root.addView(columns,new LinearLayout.LayoutParams(-1,0,1));
        }else{
            ScrollView sc=scrolling(body);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(Math.min(dp(560),dp(getResources().getConfiguration().screenWidthDp)-dp(24)),0,1);lp.gravity=Gravity.CENTER_HORIZONTAL;root.addView(sc,lp);
        }
        boolean compact=wide||landscape||getResources().getConfiguration().screenWidthDp<350;
        LinearLayout dial=card(body);if(landscape) ((LinearLayout.LayoutParams)dial.getLayoutParams()).topMargin=0;
        dial.setPadding(dp(10),dp(8),dp(10),dp(10));LinearLayout top=row();
        power=icon(R.drawable.ic_power,t(R.string.power),this::powerPressed);fixedIcon(top,power,48);
        LinearLayout info=col();info.setGravity(Gravity.CENTER);
        deviceText=text("",12,dim);status=text("",12,dim);
        for(TextView label:new TextView[]{deviceText,status}){
            label.setGravity(Gravity.CENTER);label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(label,new LinearLayout.LayoutParams(-1,-2));
        }
        info.setOnClickListener(v->{String message=status.getContentDescription()==null?"":status.getContentDescription().toString();
            new AlertDialog.Builder(this).setMessage(deviceText.getText()+(message.isEmpty()?"":"\n"+message)).setPositiveButton(R.string.ok,null).show();});
        cell(top,info,1);
        scan=icon(R.drawable.ic_scan,t(R.string.auto_scan),this::scanPressed);fixedIcon(top,scan,48);add(dial,top,0);
        LinearLayout center=row();previous=icon(R.drawable.ic_previous,t(R.string.previous),()->send(RadioService.NAV,-1));previous.setOnLongClickListener(v->{if(mode==0){send(RadioService.SEEK,2);return true;}return false;});fixedIcon(center,previous,48);
        frequency=new FrequencyText(compact?40:55);frequency.setText("91.5");frequency.setTextColor(accent);frequency.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);frequency.setSingleLine(true);frequency.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));frequency.setIncludeFontPadding(false);frequency.setOnClickListener(v->frequencyDialog());
        frequency.setContentDescription(t(R.string.freq_dialog));
        LinearLayout units=col();units.setGravity(Gravity.CENTER_HORIZONTAL);signal=new SignalIndicator();units.addView(signal,new LinearLayout.LayoutParams(dp(23),dp(17)));
        TextView mhz=text("MHz",14,dim);mhz.setSingleLine(true);mhz.setIncludeFontPadding(false);LinearLayout.LayoutParams mhzParams=new LinearLayout.LayoutParams(-2,-2);mhzParams.topMargin=dp(5);units.addView(mhz,mhzParams);units.setBaselineAlignedChildIndex(1);
        star=icon(R.drawable.ic_favorite_outline,t(R.string.favorite_add),()->toggleFavorite(currentFreq()));
        ReadoutGroup readout=new ReadoutGroup(frequency,units,star,compact?54:72);
        center.addView(readout,new LinearLayout.LayoutParams(0,-2,1));
        next=icon(R.drawable.ic_next,t(R.string.next),()->send(RadioService.NAV,1));next.setOnLongClickListener(v->{if(mode==0){send(RadioService.SEEK,1);return true;}return false;});fixedIcon(center,next,48);add(dial,center,0);
        station=text("",15,ink);station.setGravity(Gravity.CENTER);station.setLines(compact?1:2);station.setEllipsize(android.text.TextUtils.TruncateAt.END);add(dial,station,4);
        ruler=new Ruler();add(dial,ruler,2);ruler.getLayoutParams().height=dp(66);
        LinearLayout tools=row();tools.setGravity(Gravity.CENTER);
        rds=icon(R.drawable.ic_rds,t(R.string.rds),()->send(RadioService.RDS,0));mute=icon(R.drawable.ic_volume,t(R.string.mute),()->send(RadioService.MUTE,0));record=icon(R.drawable.ic_record,t(R.string.record),this::recordPressed);
        ImageButton[] icons={rds,mute,record};int[] labels={R.string.rds,R.string.mute,R.string.record};for(int i=0;i<icons.length;i++){LinearLayout tool=col();tool.setGravity(Gravity.CENTER);tool.addView(icons[i],new LinearLayout.LayoutParams(-1,dp(48)));TextView label=text(t(labels[i]),11,dim);label.setGravity(Gravity.CENTER);label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);tool.addView(label,new LinearLayout.LayoutParams(-1,-2));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0)lp.leftMargin=dp(8);tools.addView(tool,lp);}add(dial,tools,2);
        volumePanel=col();volumeText=text("",13,dim);add(volumePanel,volumeText,0);volume=new SeekBar(this);volume.setMax(15);volume.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));volume.setThumbTintList(android.content.res.ColorStateList.valueOf(accent));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){volDrag=true;}public void onStopTrackingTouch(SeekBar s){volDrag=false;send(RadioService.VOLUME,s.getProgress());}public void onProgressChanged(SeekBar s,int n,boolean user){if(user){volumeText.setText(t(R.string.fm_volume,n));if(!volDrag&&!updating)send(RadioService.VOLUME,n);}}});add(volumePanel,volume,0);add(dial,volumePanel,4);
        LinearLayout tabs=row();manual=button(t(R.string.manual),()->setMode(0));presets=button(t(R.string.presets),()->setMode(1));favorites=button(t(R.string.favorites),()->setMode(2));
        Button[] modes={manual,presets,favorites};
        for(int i=0;i<modes.length;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);if(i>0)lp.leftMargin=dp(8);tabs.addView(modes[i],lp);if(Build.VERSION.SDK_INT>=26)modes[i].setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
        if(landscape)fixedIcon(tabs,overflowButton(),48);
        add(right,tabs,wide&&landscape?0:wide?12:8);
        editBar=row();selectedLabel=text("",12,ink);selectedLabel.setMaxLines(2);cell(editBar,selectedLabel,1);
        ImageButton all=icon(R.drawable.ic_all,t(R.string.select_all),()->{Set<Integer> keys=store.read(mode).keySet();if(selected.containsAll(keys))selected.clear();else selected.addAll(keys);listKey="";render();});fixedIcon(editBar,all,48);
        rename=icon(R.drawable.ic_edit,t(R.string.rename),this::renameSelected);delete=icon(R.drawable.ic_delete,t(R.string.delete),this::deleteSelected);fixedIcon(editBar,rename,48);fixedIcon(editBar,delete,48);ImageButton done=icon(R.drawable.ic_done,t(R.string.done),()->{editing=false;selected.clear();listKey="";render();});fixedIcon(editBar,done,48);add(right,editBar,4);
        list=col();if(wide){ScrollView listScroll=scrolling(list);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1);lp.topMargin=dp(6);right.addView(listScroll,lp);}else add(right,list,6);render();
    }
    private void menu(View anchor){
        PopupMenu m=new PopupMenu(this,anchor);
        m.getMenu().add(0,1,0,t(RadioService.state.route==RadioService.DIRECT?R.string.speaker:R.string.earphones)).setEnabled(RadioService.state.power&&!RadioService.state.scanning&&!RadioService.state.seeking);m.getMenu().add(0,2,1,t(R.string.edit)).setEnabled(mode!=RadioStore.MANUAL&&!store.read(mode).isEmpty()&&!RadioService.state.scanning);
        m.getMenu().add(0,3,2,t(R.string.sleep_timer));m.getMenu().add(0,4,3,t(R.string.settings));
        m.setOnMenuItemClickListener(item->{switch(item.getItemId()){case 1:routeDialog();break;case 2:editing=true;selected.clear();listKey="";render();break;case 3:timerDialog();break;case 4:startActivity(new Intent(this,SettingsActivity.class));break;}return true;});m.show();
    }
    private int currentFreq(){RadioService.State s=RadioService.state;return s.session?s.freq:Protocol.clampFreq(prefs.getInt("freq",9150),currentBand());}
    private int currentBand(){return RadioService.state.session?RadioService.state.band:RadioService.clamp(prefs.getInt("band",0),0,Protocol.FULL);}
    private void setMode(int m){mode=m;editing=false;selected.clear();prefs.edit().putInt("tune_mode",m).apply();if(RadioService.state.session)send(RadioService.MODE,m);listKey="";render();}
    private void render(){
        if(isFinishing())return;
        
        if(frequency==null)return;
        RadioService.State s=RadioService.state;updating=true;
        if(s.session&&mode!=s.mode&&!editing){mode=s.mode;listKey="";}
        int f=currentFreq(),b=currentBand(),sp=s.session?s.spacing:RadioService.clamp(prefs.getInt("spacing",1),0,2);
        if(ruler==null||!ruler.dragging)frequency.setText(Protocol.displayMhz(f,sp));frequency.setTextColor(s.power?accent:dim);
        deviceText.setText(s.connected?t(R.string.usb_connected_short):available().isEmpty()?t(R.string.usb_not_connected):t(R.string.usb_detected));
        iconState(power,s.power);power.setContentDescription(t(s.power?R.string.power_off:R.string.power_on));if(Build.VERSION.SDK_INT>=26)power.setTooltipText(power.getContentDescription());enabled(power,!pendingPermission&&!pendingStart&&!s.busy);
        boolean on=s.power&&!s.busy;boolean tuneAllowed=on&&!s.scanning&&!s.seeking&&!s.recording;
        enabled(frequency,tuneAllowed);enabled(previous,tuneAllowed);enabled(next,tuneAllowed);enabled(ruler,tuneAllowed);
        enabled(scan,on&&PlaybackPolicy.scanAllowed(prefs.getInt("playback_mode",0)==1,s.capturing,s.recording));scan.setImageResource(s.scanning?R.drawable.ic_stop:R.drawable.ic_scan);scan.setContentDescription(t(s.scanning?R.string.cancel_scan:R.string.auto_scan));if(Build.VERSION.SDK_INT>=26)scan.setTooltipText(scan.getContentDescription());iconState(scan,s.scanning);
        enabled(rds,on&&!s.scanning);enabled(mute,on&&!s.scanning);enabled(record,on&&!s.scanning&&!s.seeking);
        record.setImageResource(s.recording?R.drawable.ic_stop:R.drawable.ic_record);record.setContentDescription(t(s.recording?R.string.stop_record:R.string.record));iconState(record,s.recording);record.setColorFilter(0xffd95b5b);
        boolean fav=store.read(RadioStore.FAVORITES).containsKey(f);star.setImageResource(fav?R.drawable.ic_favorite:R.drawable.ic_favorite_outline);star.setColorFilter(fav?0xffe9b52c:dim);star.setContentDescription(t(fav?R.string.favorite_remove:R.string.favorite_add));
        enabled(star,!s.scanning);iconState(rds,s.rds);mute.setImageResource(s.muted?R.drawable.ic_mute:R.drawable.ic_volume);mute.setContentDescription(t(s.muted?R.string.unmute:R.string.mute));iconState(mute,s.muted);
        String stationName=s.station;
        if(stationName.isEmpty()&&s.rds&&s.radioText.isEmpty())stationName=t(R.string.rds_wait);
        String stationInfo=stationName+(s.rds&&!s.radioText.isEmpty()?(stationName.isEmpty()?"":"\n")+s.radioText:"");
        station.setText(station.getMaxLines()==1?stationInfo.replace("\n"," · "):stationInfo);station.setContentDescription(stationInfo);
        station.setOnClickListener(stationInfo.isEmpty()?null:v->new AlertDialog.Builder(this).setMessage(stationInfo).setPositiveButton(R.string.ok,null).show());
        signal.setLevel(s.power&&!s.scanning&&!s.seeking?s.signalLevel:-1);
        String message=s.statusRes==0?s.status:t(s.statusRes,s.statusArgs);
        if(s.scanning)message=t(R.string.scan_active,Protocol.displayMhz(f,sp),s.scanCount);
        else if(s.seeking)message=t(R.string.seek_active);
        if(pendingPermission||pendingStart)message=t(R.string.connecting);
        if(message.equals(t(R.string.tune_complete))||message.equals(t(R.string.fm_playing))||message.equals(t(R.string.seek_found)))message="";
        if(s.deadline>0){long sec=Math.max(0,(s.deadline-SystemClock.elapsedRealtime()+999)/1000);String timer=t(R.string.timer_active,String.format(Locale.US,"%02d:%02d",sec/60,sec%60));message=message.isEmpty()?timer:message+" · "+timer;}
        status.setText(message);status.setContentDescription(message);
        if(Build.VERSION.SDK_INT>=26)status.setTooltipText(message.isEmpty()?null:message);
        volumePanel.setVisibility((prefs.getInt("playback_mode",0)==1||(s.session?s.standard:prefs.getBoolean("standard",true)))?View.GONE:View.VISIBLE);
        if(!volDrag){int v=s.session?s.volume:prefs.getInt("volume",3);volume.setProgress(v);volumeText.setText(t(R.string.fm_volume,v));}enabled(volume,on&&!s.scanning);
        active(manual,mode==0);active(presets,mode==1);active(favorites,mode==2);
        enabled(manual,!s.scanning);enabled(presets,!s.scanning);enabled(favorites,!s.scanning);
        editBar.setVisibility(editing?View.VISIBLE:View.GONE);selectedLabel.setText(t(R.string.selected,selected.size()));enabled(rename,selected.size()==1);enabled(delete,!selected.isEmpty());
        ruler.setValues(f,b,sp);renderList(f,tuneAllowed);updating=false;
    }
    private void renderList(int f,boolean allowed){
        TreeMap<Integer,String> stations=mode==0?new TreeMap<>():store.read(mode);
        TreeMap<Integer,String> fav=store.read(RadioStore.FAVORITES);
        String key=mode+"|"+stations+"|"+fav+"|"+f+"|"+editing+"|"+selected+"|"+allowed;
        if(key.equals(listKey))return;listKey=key;list.removeAllViews();
        if(mode==0){list.setVisibility(View.GONE);return;}list.setVisibility(View.VISIBLE);
        if(stations.isEmpty()){TextView empty=text(t(mode==1?R.string.no_presets:R.string.no_favorites),14,dim);empty.setPadding(dp(12),dp(12),dp(12),dp(12));add(list,empty,0);return;}
        for(Map.Entry<Integer,String> e:stations.entrySet()){
            int hz=e.getKey();String name=e.getValue();boolean favorite=fav.containsKey(hz);
            LinearLayout lineRow=row();lineRow.setPadding(dp(10),dp(5),dp(8),dp(5));lineRow.setBackground(shape(hz==f?control:panel,12));
            if(editing){CheckBox cb=new CheckBox(this);cb.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));cb.setChecked(selected.contains(hz));cb.setOnCheckedChangeListener((v,checked)->{if(checked)selected.add(hz);else selected.remove(hz);listKey="";render();});lineRow.addView(cb);}
            LinearLayout values=col();TextView freq=text(t(R.string.freq_label,Protocol.displayMhz(hz,RadioService.state.session?RadioService.state.spacing:prefs.getInt("spacing",1))),19,hz==f?accent:ink);add(values,freq,0);
            if(!name.isEmpty()){add(values,text(name,13,dim),0);}cell(lineRow,values,1);
            values.setOnClickListener(v->{if(editing){if(!selected.add(hz))selected.remove(hz);listKey="";render();}else if(allowed){if(Protocol.validFreq(hz,currentBand()))send(RadioService.TUNE,hz);else toast(t(R.string.freq_error));}});
            if(!editing){ImageButton b=icon(favorite?R.drawable.ic_favorite:R.drawable.ic_favorite_outline,t(R.string.favorite_add),()->toggleFavorite(hz));b.setColorFilter(favorite?0xffe9b52c:dim);b.setContentDescription(t(favorite?R.string.favorite_remove:R.string.favorite_add));fixedIcon(lineRow,b,48);}
            add(list,lineRow,5);
        }
    }
    private void notifyList(){listKey="";if(RadioService.state.session)send(RadioService.LIST,0);render();}
    private void toggleFavorite(int f){String n=RadioService.state.freq==f?RadioService.state.station:"";boolean added=store.toggleFavorite(f,n);toast(t(added?R.string.favorite_saved:R.string.favorite_removed));notifyList();}
    private void renameSelected(){
        if(selected.size()!=1)return;int f=selected.iterator().next();EditText e=new EditText(this);e.setSingleLine(true);e.setText(store.read(mode).get(f));e.selectAll();
        new AlertDialog.Builder(this).setTitle(R.string.station_name).setView(e).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.ok,(d,w)->{store.rename(mode,f,e.getText().toString());selected.clear();editing=false;notifyList();}).show();
    }
    private void deleteSelected(){
        if(selected.isEmpty())return;Set<Integer> copy=new TreeSet<>(selected);
        new AlertDialog.Builder(this).setTitle(R.string.delete_selected).setMessage(t(R.string.delete_confirm,copy.size())).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.delete,(d,w)->{store.remove(mode,copy);selected.clear();editing=false;notifyList();}).show();
    }
    private void frequencyDialog(){
        if(!RadioService.state.power)return;EditText e=new EditText(this);e.setSingleLine(true);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);e.setText(Protocol.mhz(currentFreq()));e.selectAll();
        AlertDialog d=new AlertDialog.Builder(this).setTitle(R.string.freq_dialog).setView(e).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.tune,null).create();
        d.setOnShowListener(x->{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{int f=Protocol.parseMhz(e.getText().toString().replace(',','.'));if(!Protocol.validFreq(f,currentBand()))throw new IllegalArgumentException();setMode(0);send(RadioService.TUNE,f);d.dismiss();}catch(Exception ex){e.setError(t(R.string.freq_error));}});e.requestFocus();d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);});d.show();
    }
    private void scanPressed(){
        if(RadioService.state.scanning){send(RadioService.CANCEL,0);return;}
        if(!store.read(RadioStore.PRESETS).isEmpty())new AlertDialog.Builder(this).setTitle(R.string.scan_confirm_title).setMessage(R.string.scan_confirm_body).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.scan,(d,w)->send(RadioService.SCAN,0)).show();
        else send(RadioService.SCAN,0);
    }
    private List<UsbDevice> available(){ArrayList<UsbDevice> a=new ArrayList<>();for(UsbDevice d:manager.getDeviceList().values())if(RadioService.supported(d))a.add(d);return a;}
    private void powerPressed(){
        if(!RadioService.state.power&&!prefs.getBoolean("pop_warned",false)){
            new AlertDialog.Builder(this).setMessage(R.string.rds_pop).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.ok,(d,w)->{prefs.edit().putBoolean("pop_warned",true).apply();powerPressed();}).show();return;
        }
        if(!RadioService.state.power&&prefs.getInt("playback_mode",0)==1&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},33);return;
        }
        if(RadioService.state.session){if(RadioService.state.power){send(RadioService.POWER,0);return;}
            List<UsbDevice> assigned=available();for(UsbDevice d:assigned)if(manager.hasPermission(d)){send(RadioService.POWER,0);return;}
            if(!assigned.isEmpty()){requestUsb(assigned.get(0));return;}toast(t(R.string.usb_missing));return;}
        List<UsbDevice> a=available();
        if(a.isEmpty()){toast(t(R.string.usb_missing));for(UsbDevice d:manager.getDeviceList().values())RadioService.log(String.format(Locale.US,"Detected %04X:%04X %s",d.getVendorId(),d.getProductId(),d.getProductName()));return;}
        if(a.size()==1)requestUsb(a.get(0));
        else{String[] names=new String[a.size()];for(int j=0;j<a.size();j++)names[j]=a.get(j).getDeviceName()+" "+a.get(j).getProductName();new AlertDialog.Builder(this).setTitle(R.string.usb_detected).setItems(names,(d,w)->requestUsb(a.get(w))).show();}
    }
    private void requestUsb(UsbDevice d){
        if(manager.hasPermission(d)){startRadio(d);return;}
        try{pendingPermission=true;render();int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
            manager.requestPermission(d,PendingIntent.getBroadcast(this,21,new Intent(PERMISSION).setPackage(getPackageName()),flags));}
        catch(Exception e){pendingPermission=false;RadioService.log("USB permission request: "+e);toast(t(R.string.usb_request_failed));render();}
    }
    private void permissionHelp(){
        new AlertDialog.Builder(this).setMessage(R.string.usb_permission).setPositiveButton(R.string.ok,null).setNeutralButton(R.string.usb_privacy_settings,(d,w)->{try{startActivity(new Intent(android.provider.Settings.ACTION_PRIVACY_SETTINGS));}catch(Exception ignored){}}).show();
    }
    private void startRadio(UsbDevice d){
        pendingStart=true;render();
        try{
            Intent i=new Intent(this,RadioService.class).setAction(RadioService.CONNECT).putExtra(RadioService.DEVICE,d);
            if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!prefs.getBoolean("asked_notifications",false)){
                prefs.edit().putBoolean("asked_notifications",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},22);}
            handler.postDelayed(()->{pendingStart=false;render();},7000);
        }catch(Exception e){pendingStart=false;RadioService.log("Start service: "+e);toast(t(R.string.service_failed));render();}
    }
    private void send(String a,int v){
        if(!RadioService.state.session){toast(t(R.string.fm_off_status));return;}
        try{startService(new Intent(this,RadioService.class).setAction(a).putExtra(RadioService.VALUE,v));}
        catch(RuntimeException e){RadioService.log("Dispatch: "+e);toast(t(R.string.service_failed));}
    }
    private void recordPressed(){if(RadioService.state.recording){send(RadioService.RECORD,0);return;}requestCapture(RadioService.DIRECT,true);}
    private void routeDialog(){
        if(!RadioService.state.power){toast(t(R.string.fm_off_status));return;}
        if(RadioService.state.route!=RadioService.DIRECT){send(RadioService.ROUTE,RadioService.DIRECT);return;}
        AudioDeviceInfo speaker=null,bt=null;int btCount=0;
        for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){int ty=d.getType();if(ty==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)speaker=d;else if(ty==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP||ty==AudioDeviceInfo.TYPE_BLE_SPEAKER||ty==AudioDeviceInfo.TYPE_BLE_HEADSET||ty==AudioDeviceInfo.TYPE_HEARING_AID){bt=d;btCount++;}}
        AudioDeviceInfo activeBt=null;
        if(Build.VERSION.SDK_INT>=33)try{for(AudioDeviceInfo d:audio.getAudioDevicesForAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())){int ty=d.getType();if(ty==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP||ty==AudioDeviceInfo.TYPE_BLE_SPEAKER||ty==AudioDeviceInfo.TYPE_BLE_HEADSET||ty==AudioDeviceInfo.TYPE_HEARING_AID){activeBt=d;break;}}}catch(RuntimeException ignored){}
        AudioDeviceInfo out=activeBt!=null?activeBt:btCount==1?bt:speaker;if(out==null){toast(t(R.string.not_supported));return;}requestCapture(out.getId(),false);
    }
    private void requestCapture(int route,boolean rec){
        pendingCapture=route;pendingRecord=rec?1:0;
        if(!prefs.getBoolean("capture_warned",false)){
            new AlertDialog.Builder(this).setMessage(R.string.route_experimental).setNegativeButton(R.string.cancel,(d,w)->pendingCapture=-2)
                .setPositiveButton(R.string.ok,(d,w)->{prefs.edit().putBoolean("capture_warned",true).apply();capturePermission();}).show();
        }else capturePermission();
    }
    private void capturePermission(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},31);return;}
        if(pendingRecord==1&&Build.VERSION.SDK_INT<=28&&checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},32);return;}
        if(pendingCapture!=-2){if(pendingRecord==1)send(RadioService.RECORD,1);else send(RadioService.ROUTE,pendingCapture);}
        pendingCapture=-2;pendingRecord=0;
    }
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] grant){
        super.onRequestPermissionsResult(req,p,grant);
        if(req==33){if(grant.length>0&&grant[0]==PackageManager.PERMISSION_GRANTED)powerPressed();else toast(t(R.string.capture_permission));return;}
        if(req==31||req==32){if(grant.length>0&&grant[0]==PackageManager.PERMISSION_GRANTED)capturePermission();else{toast(t(req==31?R.string.capture_permission:R.string.storage_permission));pendingCapture=-2;pendingRecord=0;}}
    }
    private void timerDialog(){
        if(!RadioService.state.session){toast(t(R.string.fm_off_status));return;}
        String[] items={t(R.string.off),t(R.string.minutes_5),t(R.string.minutes_10),t(R.string.minutes_30),t(R.string.hours_1),t(R.string.custom)};
        int[] minutes={0,5,10,30,60};new AlertDialog.Builder(this).setTitle(R.string.sleep_timer).setItems(items,(d,w)->{if(w==5)customTimer();else send(RadioService.TIMER,minutes[w]);}).setNegativeButton(R.string.cancel,null).show();
    }
    private void customTimer(){
        LinearLayout l=col();l.setPadding(dp(20),dp(8),dp(20),0);
        EditText h=new EditText(this),m=new EditText(this);for(EditText e:new EditText[]{h,m}){e.setInputType(InputType.TYPE_CLASS_NUMBER);e.setSingleLine(true);}h.setText("0");m.setText("15");
        add(l,text(t(R.string.hours),14,ink),0);add(l,h,0);add(l,text(t(R.string.minutes),14,ink),0);add(l,m,0);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(R.string.sleep_timer).setView(l).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.ok,null).create();d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{try{int hours=Integer.parseInt(h.getText().toString()),mins=Integer.parseInt(m.getText().toString());if(hours<0||hours>24||mins<0||mins>=60||hours*60+mins<1||hours*60+mins>1440)throw new IllegalArgumentException();send(RadioService.TIMER,hours*60+mins);d.dismiss();}catch(Exception e){m.setError(t(R.string.invalid_timer));}}));d.show();
    }
    private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
    /** Center the actual content width, not a stretched frequency TextView. */
    private final class ReadoutGroup extends ViewGroup {
        final View number,units,favorite;final int nominalHeight;
        int numberTop,unitsTop,starTop;
        ReadoutGroup(View number,View units,View favorite,int height){
            super(MainActivity.this);this.number=number;this.units=units;this.favorite=favorite;nominalHeight=dp(height);
            addView(number);addView(units);addView(favorite);
        }
        @Override protected void onMeasure(int ws,int hs){
            int available=MeasureSpec.getSize(ws),icon=dp(48),gap=dp(5);
            favorite.measure(MeasureSpec.makeMeasureSpec(icon,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(icon,MeasureSpec.EXACTLY));
            units.measure(MeasureSpec.makeMeasureSpec(Math.max(0,available-icon-gap),MeasureSpec.AT_MOST),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            int remaining=Math.max(0,available-icon-gap-units.getMeasuredWidth());
            number.measure(MeasureSpec.makeMeasureSpec(remaining,MeasureSpec.AT_MOST),MeasureSpec.makeMeasureSpec(nominalHeight,MeasureSpec.EXACTLY));
            int nb=Math.max(0,number.getBaseline()),ub=Math.max(0,units.getBaseline());
            int baseline=Math.max(nb,ub);
            int contentHeight=baseline+Math.max(number.getMeasuredHeight()-nb,units.getMeasuredHeight()-ub);
            int height=Math.max(icon,contentHeight);
            int centerOffset=(height-contentHeight)/2;
            numberTop=centerOffset+baseline-nb;unitsTop=centerOffset+baseline-ub;starTop=(height-icon)/2;
            setMeasuredDimension(resolveSize(available,ws),resolveSize(height,hs));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            int groupWidth=number.getMeasuredWidth()+dp(5)+units.getMeasuredWidth()+favorite.getMeasuredWidth();
            int x=Math.max(0,(getWidth()-groupWidth)/2);
            number.layout(x,numberTop,x+number.getMeasuredWidth(),numberTop+number.getMeasuredHeight());x+=number.getMeasuredWidth()+dp(5);
            units.layout(x,unitsTop,x+units.getMeasuredWidth(),unitsTop+units.getMeasuredHeight());x+=units.getMeasuredWidth();
            favorite.layout(x,starTop,x+favorite.getMeasuredWidth(),starTop+favorite.getMeasuredHeight());
        }
    }
    private final class FrequencyText extends TextView {
        final int maxSp;
        FrequencyText(int maxSp){super(MainActivity.this);this.maxSp=maxSp;}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            float size=sp(maxSp);
            Paint p=new Paint(getPaint());p.setTextSize(size);
            int w=View.MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
            float width=p.measureText(getText().toString());
            if(View.MeasureSpec.getMode(widthSpec)!=View.MeasureSpec.UNSPECIFIED&&w>0&&width>w)size*=w/width;
            int h=View.MeasureSpec.getSize(heightSpec)-getPaddingTop()-getPaddingBottom();
            Paint.FontMetrics fm=p.getFontMetrics();float fontHeight=fm.descent-fm.ascent;
            if(h>0&&fontHeight>h)size=Math.min(size,sp(maxSp)*h/fontHeight);
            if(Math.abs(getTextSize()-size)>.1f)setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size);
            super.onMeasure(widthSpec,heightSpec);
        }
    }
    private final class SignalIndicator extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);int level=-2;
        SignalIndicator(){super(MainActivity.this);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);setLevel(-1);}
        void setLevel(int value){
            if(level==value)return;level=value;
            setContentDescription(t(level<0?R.string.no_signal:R.string.signal_quality,level+1));invalidate();
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float w=getWidth(),h=getHeight();
            if(level<0)return;
            float bar=w/6f,gap=w/12f,left=(w-4*bar-3*gap)/2;
            for(int i=0;i<4;i++){paint.setColor(i<level?accent:line);float top=h-(i+1)*h/4f;float x=left+i*(bar+gap);c.drawRoundRect(x,top,x+bar,h,dp(1),dp(1),paint);}
        }
    }
    private final class Ruler extends View{
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);int f=9150,b=0,sp=1;boolean dragging;int dragFreq;
        Ruler(){super(MainActivity.this);setContentDescription(t(R.string.freq_dialog));setFocusable(true);}
        void setValues(int freq,int band,int spacing){f=freq;b=band;sp=spacing;invalidate();}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float left=dp(15),right=getWidth()-dp(15),y=dp(30),w=right-left;
            if(w<=0)return;int low=Protocol.LOW[b],high=Protocol.HIGH[b],range=high-low;int major=300;while(w/(range/(float)major)<dp(36)&&major<1200)major+=300;int tick=major/6;if(w/(range/(float)tick)<dp(5))tick=major/3;
            paint.setStrokeWidth(Math.max(1,dp(1.2f)));paint.setTextSize(Math.min(sp(11),dp(16)));paint.setTextAlign(Paint.Align.CENTER);
            for(int n=low;n<=high;n+=tick){
                float x=left+w*(n-low)/range;int offset=n-low;boolean isMajor=offset%major==0;
                paint.setColor(isMajor?dim:line);c.drawLine(x,y,x,y+dp(isMajor?17:11),paint);
                if(isMajor)c.drawText(String.format(Locale.US,"%.0f",n/100.0),x,dp(20),paint);
            }
            float x=left+w*((dragging?dragFreq:f)-low)/range;paint.setColor(accent);paint.setStrokeWidth(dp(3));c.drawLine(x,y-dp(6),x,y+dp(25),paint);c.drawCircle(x,y+dp(25),dp(5),paint);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent event){
            if(!isEnabled())return false;int a=event.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_MOVE||a==MotionEvent.ACTION_UP){
                getParent().requestDisallowInterceptTouchEvent(true);dragging=true;float width=getWidth()-dp(30);if(width<=0)return true;
                float fraction=Math.max(0,Math.min(1,(event.getX()-dp(15))/width));int raw=Protocol.LOW[b]+Math.round((Protocol.HIGH[b]-Protocol.LOW[b])*fraction);
                int step=Protocol.STEP[sp];dragFreq=Protocol.clampFreq(Protocol.LOW[b]+Math.round((raw-Protocol.LOW[b])/(float)step)*step,b);frequency.setText(Protocol.displayMhz(dragFreq,sp));invalidate();
                if(a==MotionEvent.ACTION_UP){dragging=false;getParent().requestDisallowInterceptTouchEvent(false);setMode(0);send(RadioService.TUNE,dragFreq);performClick();}return true;
            }
            if(a==MotionEvent.ACTION_CANCEL){dragging=false;invalidate();return true;}return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
