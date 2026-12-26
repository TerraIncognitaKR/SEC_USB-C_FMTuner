package com.terraincognitakr.sec.usbc.fmtuner;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.hardware.usb.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.util.Log;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;

/** The only owner of the USB connection; all vendor transactions run on one worker. */
public final class RadioService extends Service {
    static final String BASE="com.terraincognitakr.sec.usbc.fmtuner.";
    static final String STATE=BASE+"STATE", CONNECT=BASE+"CONNECT", POWER=BASE+"POWER", STOP=BASE+"STOP", TUNE=BASE+"TUNE", NAV=BASE+"NAV",
        SEEK=BASE+"SEEK", CANCEL=BASE+"CANCEL", SCAN=BASE+"SCAN", MUTE=BASE+"MUTE", VOLUME=BASE+"VOLUME", BAND=BASE+"BAND", SPACING=BASE+"SPACING",
        MONO=BASE+"MONO", RDS=BASE+"RDS", REFRESH=BASE+"REFRESH", CLAIM=BASE+"CLAIM", MODE=BASE+"MODE", MEDIA=BASE+"MEDIA",
        LIVE_RSSI=BASE+"LIVE_RSSI", DUMP_REGISTERS=BASE+"DUMP_REGISTERS", TIMER=BASE+"TIMER", ROUTE=BASE+"ROUTE", RECORD=BASE+"RECORD", LIST=BASE+"LIST", PLAYBACK=BASE+"PLAYBACK";
    static final String DEVICE="device", VALUE="value";
    static final int NOTIF=100;
    static final String CHANNEL="fm_session_v2";
    static final int DIRECT=-1;
    static final class State {
        final boolean session,connected,power,muted,mono,rds,scanning,seeking,busy,claimed,recording,capturing,standard,exit;
        final int freq,volume,band,spacing,strength,signalLevel,mode,route,scanCount;
        final long deadline;
        final String device,status,station,radioText,recordName;
        final int statusRes;
        final Object[] statusArgs;
        State(boolean session,boolean connected,boolean power,boolean muted,boolean mono,boolean rds,boolean scanning,boolean seeking,boolean busy,boolean claimed,
              boolean recording,boolean capturing,boolean standard,boolean exit,int freq,int volume,int band,int spacing,int strength,int signalLevel,int mode,int route,int scanCount,long deadline,
              String device,String status,String station,String radioText,String recordName,int statusRes,Object[] statusArgs){
            this.session=session;this.connected=connected;this.power=power;this.muted=muted;this.mono=mono;this.rds=rds;this.scanning=scanning;this.seeking=seeking;this.busy=busy;this.claimed=claimed;
            this.recording=recording;this.capturing=capturing;this.standard=standard;this.exit=exit;
            this.freq=freq;this.volume=volume;this.band=band;this.spacing=spacing;this.strength=strength;this.signalLevel=signalLevel;this.mode=mode;this.route=route;this.scanCount=scanCount;this.deadline=deadline;
            this.device=device;this.status=status;this.station=station;this.radioText=radioText;this.recordName=recordName;this.statusRes=statusRes;this.statusArgs=statusArgs.clone();
        }
    }
    static volatile State state=new State(false,false,false,true,false,false,false,false,false,false,false,false,true,false,
        9150,3,0,1,-1,-1,RadioStore.MANUAL,DIRECT,0,0,"","","","","",0,new Object[0]);
    private static final ArrayDeque<String> LOG=new ArrayDeque<>();
    static synchronized void log(String msg){LOG.addLast(new SimpleDateFormat("HH:mm:ss.SSS",Locale.US).format(new Date())+" "+msg);while(LOG.size()>500)LOG.removeFirst();Log.i("EOIC100FM",msg);}
    static synchronized String logs(){return android.text.TextUtils.join("\n",LOG);}
    static boolean supported(UsbDevice d){return d!=null&&d.getVendorId()==0x04e8&&(d.getProductId()==0xa054||d.getProductId()==0xa059||d.getProductId()==0xa05b);}
    private HandlerThread thread;private Handler worker,main;
    private UsbManager manager;private AudioManager audio;private NotificationManager notifications;private UsbDevice dev;private UsbDeviceConnection conn;private UsbInterface if4;private Protocol protocol;
    private PowerManager.WakeLock sessionWake;private RadioStore store;private SharedPreferences prefs;private android.media.session.MediaSession media;private AudioFocusRequest focusRequest;
    private boolean active,connected,power,muted=true,mono,rds,seeking,busy,claimed,captureMode,recording,recordPending,standard=true,exiting,closing,focusHeld,focusPaused,ducked,scanMute;
    private boolean androidPlayback;
    private boolean scanResumeCapture;
    private int scanRoute=DIRECT;
    private int freq=9150,volume=3,band=0,hardwareBand=-1,spacing=1,strength=-1,mode=0,route=DIRECT,bitrate=192,queryErrors,lastSystemVolume=-1,generation;
    private long sleepDeadline,seekDeadline,seekEarliest,registerRetryAt;
    private boolean rssiReadFailed,registerReadFailed;
    private final SignalSchedule signalSchedule=new SignalSchedule();
    private final CaptureSignal captureSignal=new CaptureSignal();
    private TunerDiagnostics tunerDiagnostics;
    private String statusRegister="Unavailable",idRegisters="Not read";
    private byte[] lastRegisterRssi;
    private boolean idAttempted;
    static volatile String registerDump="No register dump yet.";
    private final SignalReading signalReading=new SignalReading();
    static volatile String signalDiagnostics="RSSI source: Unavailable";
    private String lastRssiBytes="Unavailable";
    private String deviceLabel="",status="",lastEvent="",recordName="",notificationKey="";
    private int statusRes;
    private Object[] statusArgs=new Object[0];
    private volatile Context languageContext;
    private final SharedPreferences.OnSharedPreferenceChangeListener languageListener=(p,k)->{
        if(AppLanguage.KEY.equals(k)&&worker!=null)worker.post(this::refreshLanguage);
    };
    private String tr(int res,Object... args){
        Context context=languageContext;
        if(context==null)context=getBaseContext();
        return args.length==0?context.getString(res):context.getString(res,args);
    }
    private void updateLanguageContext(){
        languageContext=AppLanguage.wrap(getBaseContext(),AppLanguage.selected(getBaseContext()));
        if(Build.VERSION.SDK_INT>=26)notifications.createNotificationChannel(new NotificationChannel(CHANNEL,tr(R.string.short_name),NotificationManager.IMPORTANCE_LOW));
    }
    private void refreshLanguage(){
        if(closing)return;
        updateLanguageContext();
        notificationKey="";
        publish();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        if(worker!=null)worker.post(this::refreshLanguage);
    }
    private final RdsDecoder decoder=new RdsDecoder();private AudioBridge bridge;
    private final TreeSet<Integer> scanFound=new TreeSet<>();private boolean scanning;private int scanStart,scanLast,scanIterations,scanSegment,seekDir,seekHops,seekOrigin;
    private long nextScanAt;
    private boolean scanFirst;
    private int scanRepeatRetries;
    private final AudioManager.OnAudioFocusChangeListener focusListener=change->{if(worker!=null)worker.post(()->focusChange(change));};
    private final BroadcastReceiver detach=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){UsbDevice d=i.getParcelableExtra(UsbManager.EXTRA_DEVICE);if(d!=null)worker.post(()->{if(dev!=null&&d.getDeviceName().equals(dev.getDeviceName()))end(R.string.usb_detached,false,false);});}};
    @Override public void onCreate(){
        super.onCreate();manager=(UsbManager)getSystemService(USB_SERVICE);audio=(AudioManager)getSystemService(AUDIO_SERVICE);notifications=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        main=new Handler(Looper.getMainLooper());thread=new HandlerThread("fm-usb");thread.start();worker=new Handler(thread.getLooper());
        sessionWake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"EOIC100FM:timer-or-capture");sessionWake.setReferenceCounted(false);
        store=new RadioStore(this);prefs=store.preferences();loadSettings();updateLanguageContext();prefs.registerOnSharedPreferenceChangeListener(languageListener);setStatus(R.string.fm_ready,0);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(detach,new IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED),RECEIVER_NOT_EXPORTED);else registerReceiver(detach,new IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED));
        media=new android.media.session.MediaSession(this,"usb-fm");media.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS|MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        media.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){worker.post(()->{if(!power)command(POWER,0);else{muted=false;tryApplyAudio();publish();}});}
            @Override public void onPause(){worker.post(()->{if(power)command(POWER,0);});}
            @Override public void onStop(){worker.post(()->end(R.string.session_ended,true,false));}
            @Override public void onSkipToPrevious(){worker.post(()->command(NAV,-1));}
            @Override public void onSkipToNext(){worker.post(()->command(NAV,1));}
        },main);
    }
    void loadSettings(){
        band=clamp(prefs.getInt("band",0),0,Protocol.FULL);spacing=clamp(prefs.getInt("spacing",1),0,2);freq=Protocol.clampFreq(prefs.getInt("freq",9150),band);
        volume=clamp(prefs.getInt("volume",3),0,15);mode=clamp(prefs.getInt("tune_mode",0),0,2);mono=prefs.getBoolean("mono",false);standard=prefs.getBoolean("standard",true);bitrate=prefs.getInt("bitrate",192);
        androidPlayback=prefs.getInt("playback_mode",0)==1;
        signalSchedule.setLive(prefs.getBoolean("live_rssi",true),SystemClock.elapsedRealtime(),false);
    }
    static int clamp(int n,int min,int max){return Math.max(min,Math.min(max,n));}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        String cmd=i.getAction();int value=i.getIntExtra(VALUE,0);
        if(CONNECT.equals(cmd)){
            UsbDevice d=i.getParcelableExtra(DEVICE);
            try{startForegroundNow(prefs.getInt("playback_mode",0)==1);}catch(RuntimeException e){log("Foreground start: "+e);setStatus(R.string.service_failed,0);active=false;publish();stopSelf();return START_NOT_STICKY;}
            worker.post(()->{if(closing)return;active=true;dev=d;loadSettings();command(POWER,0);worker.removeCallbacks(poll);worker.postDelayed(poll,300);});
        }else{
            // Foreground microphone permission must be acquired while the Activity is visible.
            if(!microphoneForeground&&((ROUTE.equals(cmd)&&(value!=DIRECT||prefs.getInt("playback_mode",0)==1))||(RECORD.equals(cmd)&&value==1)||(PLAYBACK.equals(cmd)&&value==1)||(POWER.equals(cmd)&&!state.power&&prefs.getInt("playback_mode",0)==1))){
                try{startForegroundNow(true);}catch(RuntimeException e){log("Capture foreground permission: "+e);worker.post(()->{setStatus(R.string.capture_permission,3000);publish();});return START_NOT_STICKY;}
            }
            worker.post(()->command(cmd,value));
        }
        return START_NOT_STICKY;
    }
    private volatile boolean microphoneForeground;
    private void startForegroundNow(boolean microphone){
        Notification n=notification(state);
        if(Build.VERSION.SDK_INT>=29){
            int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE|ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK;
            if(microphone&&Build.VERSION.SDK_INT>=30)type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            startForeground(NOTIF,n,type);microphoneForeground=microphone;
        }else{startForeground(NOTIF,n);microphoneForeground=microphone;}
    }
    private PendingIntent action(String cmd,int v,int code){return PendingIntent.getService(this,code,new Intent(this,RadioService.class).setAction(cmd).putExtra(VALUE,v),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private Notification notification(State s){
        PendingIntent open=PendingIntent.getActivity(this,10,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        String title=tr(R.string.freq_label,Protocol.displayMhz(s.freq,s.spacing));String info=s.station.isEmpty()?store==null?"":store.nameFor(s.mode,s.freq):s.station;
        if(info.isEmpty()&&s.rds)info=s.radioText.isEmpty()?tr(R.string.rds_wait):s.radioText;
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat_radio).setContentTitle(title).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setShowWhen(false)
            .addAction(R.drawable.ic_previous,tr(R.string.previous),action(NAV,-1,11))
            .addAction(R.drawable.ic_power,tr(s.power?R.string.power_off:R.string.power_on),action(POWER,0,12))
            .addAction(R.drawable.ic_next,tr(R.string.next),action(NAV,1,13))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel,tr(R.string.stop),action(STOP,0,14));
        if(!info.isEmpty())b.setContentText(info);
        if(media!=null)b.setStyle(new Notification.MediaStyle().setMediaSession(media.getSessionToken()).setShowActionsInCompactView(0,1,2));
        return b.build();
    }
    private void updateWake(){
        if(sessionWake==null)return;boolean need=active&&!closing&&(sleepDeadline>0||captureMode||scanResumeCapture);
        if(need&&!sessionWake.isHeld())sessionWake.acquire(25*60*60*1000L);else if(!need&&sessionWake.isHeld())sessionWake.release();
    }
    private void publish(){
        updateWake();
        boolean rdsOn=power&&rds;
        String station=rdsOn?decoder.station:"";
        if(station.isEmpty()&&store!=null)station=store.nameFor(mode,freq);
        State s=new State(active,connected,power,muted||focusPaused,mono,rdsOn,scanning,seeking,busy,claimed,recording||recordPending,captureMode,standard,exiting,
            freq,volume,band,spacing,power&&!scanning&&!seeking?strength:-1,power&&!scanning&&!seeking?signalReading.level():-1,mode,route,scanFound.size(),sleepDeadline,deviceLabel,status,station,rdsOn?decoder.radioText:"",recordName,statusRes,statusArgs);
        state=s;sendBroadcast(new Intent(STATE).setPackage(getPackageName()));
        if(media!=null){
            String title=tr(R.string.freq_label,Protocol.displayMhz(freq,spacing));String subtitle=station.isEmpty()&&rdsOn?(decoder.radioText.isEmpty()?tr(R.string.rds_wait):decoder.radioText):station;
            MediaMetadata.Builder metadata=new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title);
            if(!subtitle.isEmpty())metadata.putString(MediaMetadata.METADATA_KEY_ARTIST,subtitle);media.setMetadata(metadata.build());
            media.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(power&&!focusPaused?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,PlaybackState.PLAYBACK_POSITION_UNKNOWN,power&&!focusPaused?1:0).build());
            media.setActive(active);media.setPlaybackToLocal(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build());
        }
        String key=freq+"|"+spacing+"|"+station+"|"+rdsOn+"|"+(rdsOn&&station.isEmpty()?decoder.radioText:"")+"|"+power+"|"+mode+"|"+active+"|"+standard;
        if(active&&!key.equals(notificationKey)){notificationKey=key;try{notifications.notify(NOTIF,notification(s));}catch(RuntimeException e){log("Notify: "+e);}}
    }
    private final Runnable clearTransientStatus=()->{if(!closing){status="";statusRes=0;statusArgs=new Object[0];publish();}};
    private void setStatus(String value,long duration){
        worker.removeCallbacks(clearTransientStatus);status=value;statusRes=0;statusArgs=new Object[0];
        if(duration>0&&!closing)worker.postDelayed(clearTransientStatus,duration);
    }
    private void setStatus(int res,long duration,Object... args){
        setStatus(tr(res,args),duration);
        statusRes=res;statusArgs=args.clone();
    }
    private void remember(){prefs.edit().putInt("freq",freq).putInt("band",band).putInt("spacing",spacing).putInt("volume",volume).putInt("tune_mode",mode)
        .putBoolean("mono",mono).putBoolean("standard",standard).apply();}
    private void command(String cmd,int value){
        if(closing)return;
        if(STOP.equals(cmd)){end(R.string.session_ended,true,false);return;}
        if(TIMER.equals(cmd)){sleepDeadline=value>0?SystemClock.elapsedRealtime()+Math.min(value,1440)*60000L:0;updateWake();publish();return;}
        if(MODE.equals(cmd)){mode=clamp(value,0,2);remember();publish();return;}
        if(LIST.equals(cmd)){publish();return;}
        if(LIVE_RSSI.equals(cmd)){
            boolean live=value!=0;
            prefs.edit().putBoolean("live_rssi",live).apply();
            if(signalSchedule.live()!=live){
                if(!captureMode)resetSignal();
                signalSchedule.setLive(live,SystemClock.elapsedRealtime(),power&&!captureMode&&!scanning&&!seeking);
                publish();
            }
            return;
        }
        busy=true;publish();
        try{
            if(!captureMode&&!(POWER.equals(cmd)&&power)&&tunerDiagnostics!=null&&tunerDiagnostics.needsDisable())tunerDiagnostics.cleanup();
            if(POWER.equals(cmd)){if(power)powerOff();else powerOn();}
            else if(PLAYBACK.equals(cmd)){changePlayback(value==1);}
            else if(MEDIA.equals(cmd)){standard=value==0;remember();if(power){if(standard){if(!acquireFocus()){powerOff();throw new IOException(tr(R.string.focus_denied));}}else abandonFocus();applyAudio();}}
            else if(BAND.equals(cmd)||SPACING.equals(cmd)||MONO.equals(cmd)){
                if(scanning||seeking||recordPending||recording)throw new IOException(tr(R.string.busy));
                if(BAND.equals(cmd)){int old=band,oldFreq=freq;band=clamp(value,0,Protocol.FULL);try{if(power)tune(Protocol.clampFreq(freq,band));else freq=Protocol.clampFreq(freq,band);}catch(IOException x){band=old;try{if(power)tune(oldFreq);}catch(IOException rollback){log("Band rollback: "+rollback);}throw x;}}
                else if(SPACING.equals(cmd)){spacing=clamp(value,0,2);if(power){protocol.set(Protocol.SPACING,spacing);spacing=readEnum(Protocol.G_SPACING,3);}}
                else{mono=value!=0;if(power){protocol.set(Protocol.MONO,mono?1:0);mono=protocol.get8(Protocol.G_MONO)!=0;}}
                remember();
            }else if(!power)throw new IOException(tr(R.string.fm_off_status));
            else if(DUMP_REGISTERS.equals(cmd)){
                if(scanning||seeking||recording||recordPending||captureMode)throw new IOException(tr(R.string.busy));
                dumpRegisters();
            }
            else if(CANCEL.equals(cmd)){if(scanning)finishScan(false,false);else cancelSeek();}
            else if(MUTE.equals(cmd)){muted=!muted;applyAudio();}
            else if(VOLUME.equals(cmd)){volume=clamp(value,0,15);remember();applyAudio();}
            else if(REFRESH.equals(cmd)){refresh();applyAudio();queryErrors=0;}
            else if(CLAIM.equals(cmd)){if(if4==null)throw new IOException("IF4 unavailable");if(value!=0&&!claimed){if(!conn.claimInterface(if4,false))throw new IOException("IF4 busy");claimed=true;}else if(value==0&&claimed){conn.releaseInterface(if4);claimed=false;}}
            else if(RECORD.equals(cmd)){if(value==1)beginRecording();else stopRecording();}
            else if(ROUTE.equals(cmd)){changeRoute(value);}
            else if(RDS.equals(cmd)){protocol.set(Protocol.RDS,rds?0:1);rds=protocol.get8(Protocol.G_RDS)!=0;decoder.clear();}
            else if(recording||recordPending)throw new IOException(tr(R.string.frequency_locked));
            else if(scanning)throw new IOException(tr(R.string.busy));
            else if(SCAN.equals(cmd)){if(!PlaybackPolicy.scanAllowed(androidPlayback,captureMode,recording||recordPending))throw new IOException(tr(R.string.scan_capture_busy));startScan();}
            else if(SEEK.equals(cmd)){cancelSeek();seekHops=0;seekOrigin=freq;beginSeek(value==1?1:2);}
            else if(TUNE.equals(cmd)){cancelSeek();tune(value);}
            else if(NAV.equals(cmd)){cancelSeek();navigate(value>0);}
        }catch(Exception e){log("Command "+cmd+": "+e);setStatus(R.string.command_failed,3000,e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
        finally{if(power&&!captureMode&&!scanning&&!seeking&&signalSchedule.live()&&signalSchedule.deadline()==SignalSchedule.NEVER)signalSchedule.tuned(SystemClock.elapsedRealtime()+100);busy=false;publish();}
    }
    private int readEnum(int cmd,int count)throws IOException{int n=protocol.get8(cmd);if(n<0||n>=count)throw new IOException("Invalid GET "+cmd+": "+n);return n;}
    private void open()throws IOException{
        if(connected)return;
        if(dev==null||!supported(dev)||!manager.hasPermission(dev))throw new IOException(tr(R.string.usb_permission));
        conn=manager.openDevice(dev);if(conn==null)throw new IOException("openDevice returned null");
        deviceLabel=String.format(Locale.US,"%04X:%04X",dev.getVendorId(),dev.getProductId());
        log("USB "+deviceLabel+" "+dev.getDeviceName()+" "+dev.getProductName());
        for(int i=0;i<dev.getInterfaceCount();i++){
            UsbInterface f=dev.getInterface(i);log("IF "+f.getId()+" alt="+f.getAlternateSetting()+" class="+f.getInterfaceClass());
            if(f.getId()==4&&f.getAlternateSetting()==0)if4=f;
            for(int j=0;j<f.getEndpointCount();j++){UsbEndpoint ep=f.getEndpoint(j);log(String.format(Locale.US," EP %02X type=%d max=%d",ep.getAddress(),ep.getType(),ep.getMaxPacketSize()));}
        }
        byte[] raw=conn.getRawDescriptors();if(raw!=null)for(int i=0;i<Math.min(raw.length,4096);i+=64)log("DESC "+Protocol.hex(Arrays.copyOfRange(raw,i,Math.min(raw.length,i+64))));
        protocol=new Protocol((type,req,val,index,data,timeout)->{
            if(conn==null)throw new IOException("USB closed");
            int n=conn.controlTransfer(type,req,val,index,data,data.length,timeout);
            if(!(req==Protocol.GET&&(val==Protocol.G_RSSI||val==Protocol.G_REGISTER))&&!(req==Protocol.SET&&val==Protocol.TEST_MODE)&&(req!=Protocol.QUERY||n<0))log(String.format(Locale.US,"CTRL %02X %02X value=%04X index=%04X len=%d -> %d %s",type,req,val,index,data.length,n,n>0?Protocol.hex(Arrays.copyOf(data,Math.min(n,data.length))):""));
            return n;
        });
        tunerDiagnostics=new TunerDiagnostics(protocol,SystemClock::sleep);
        registerRetryAt=0;registerReadFailed=false;idAttempted=false;idRegisters="Not read";registerDump="No register dump yet.";
        connected=true;
        try{log("Version "+Protocol.hex(protocol.get(Protocol.G_VERSION)));}catch(IOException e){log("GET version unsupported: "+e);}
    }
    private void powerOn()throws IOException{
        if(androidPlayback&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)throw new IOException(tr(R.string.capture_permission));
        if(standard&&!acquireFocus())throw new IOException(tr(R.string.focus_denied));
        int wantedFreq=freq,wantedBand=band,wantedSpacing=spacing;
        try{
            open();
            if(protocol.get8(Protocol.G_RECORD)!=0)throw new IOException("Recording mode already active; reconnect the earphones");
            if(protocol.get8(Protocol.G_POWER)==0){protocol.set(Protocol.POWER,1);SystemClock.sleep(200);}
            if(protocol.get8(Protocol.G_POWER)==0)throw new IOException("FM power readback OFF");
            protocol.set(Protocol.MUTE,1);protocol.set(Protocol.VOLUME,0);
            if(protocol.get8(Protocol.G_MUTE)==0)throw new IOException("Mute not confirmed");
            power=true;muted=!standard;focusPaused=false;ducked=false;
            configureBand(wantedBand,wantedSpacing,wantedFreq);
            tune(Protocol.clampFreq(wantedFreq,band));
            try{protocol.set(Protocol.MONO,mono?1:0);mono=protocol.get8(Protocol.G_MONO)!=0;}catch(IOException e){log("Mono: "+e);}
            try{rds=protocol.get8(Protocol.G_RDS)!=0;}catch(IOException e){rds=false;}
            lastSystemVolume=-1;queryErrors=0;if(androidPlayback)enterCapture(DIRECT,false);else applyAudio();setStatus(muted?R.string.fm_muted:R.string.fm_playing,0);remember();
        }catch(IOException e){
            // Never leave a newly enabled tuner running after a failed startup.
            stopBridge();
            if(connected){try{if(protocol.get8(Protocol.G_RECORD)!=0)protocol.set(Protocol.RECORD,0);if(protocol.get8(Protocol.G_POWER)!=0){protocol.set(Protocol.MUTE,1);protocol.set(Protocol.POWER,0);}}catch(Exception x){log("Startup rollback: "+x);}}
            power=false;captureMode=false;releaseUsb();abandonFocus();throw e;
        }
    }
    private void selectHardware(int hw)throws IOException{
        if(hardwareBand==hw)return;
        protocol.set(Protocol.BAND,hw);int read=readEnum(Protocol.G_BAND,4);
        hardwareBand=read;if(read!=hw)throw new IOException("Band readback mismatch: "+read+" != "+hw);
    }
    private void configureBand(int b,int sp,int f)throws IOException{
        hardwareBand=-1;selectHardware(Protocol.hardwareBand(b,f));
        protocol.set(Protocol.SPACING,sp);spacing=readEnum(Protocol.G_SPACING,3);
    }
    private void powerOff()throws IOException{
        IOException failure=null;
        if(scanning){scanning=false;nextScanAt=0;freq=scanStart;muted=scanMute;}scanResumeCapture=false;
        try{cancelSeek();}catch(IOException e){failure=e;}
        stopBridge();
        if(!captureMode&&tunerDiagnostics!=null&&tunerDiagnostics.needsDisable())try{tunerDiagnostics.cleanup();}catch(IOException e){log("Test Mode OFF before power off: "+e);}
        if(connected){
            try{
                if(captureMode||protocol.get8(Protocol.G_RECORD)!=0){protocol.set(Protocol.RECORD,0);if(protocol.get8(Protocol.G_RECORD)!=0)throw new IOException("Recording mode still on");}
                if(protocol.get8(Protocol.G_POWER)!=0){try{protocol.set(Protocol.MUTE,1);protocol.set(Protocol.VOLUME,0);}catch(IOException e){log("Silence before off: "+e);}
                    protocol.set(Protocol.POWER,0);if(protocol.get8(Protocol.G_POWER)!=0)throw new IOException("FM power still on");}
            }catch(IOException e){failure=e;}
        }
        power=false;captureMode=false;route=DIRECT;recording=recordPending=false;muted=true;rds=false;seeking=false;resetSignal();decoder.clear();releaseUsb();abandonFocus();remember();setStatus(R.string.fm_off_status,0);
        if(failure!=null)throw failure;
    }
    private void releaseUsb(){
        if(!captureMode&&tunerDiagnostics!=null&&tunerDiagnostics.needsDisable())try{tunerDiagnostics.cleanup();}catch(IOException e){log("Test Mode OFF before close: "+e);}
        tunerDiagnostics=null;registerDump="No register dump yet.";
        if(conn!=null){if(if4!=null&&claimed)try{conn.releaseInterface(if4);}catch(Exception ignored){}conn.close();}
        conn=null;protocol=null;connected=false;claimed=false;if4=null;hardwareBand=-1;resetSignal();
    }
    private void tune(int f)throws IOException{
        if(!Protocol.validFreq(f,band))throw new IOException(tr(R.string.freq_error));
        tuneHardware(f,Protocol.hardwareBand(band,f));
    }
    private void tuneHardware(int f,int hw)throws IOException{
        boolean changed=hardwareBand!=hw;
        if(changed&&!scanning&&!captureMode)protocol.set(Protocol.MUTE,1);
        selectHardware(hw);if(changed){protocol.set(Protocol.SPACING,spacing);spacing=readEnum(Protocol.G_SPACING,3);}
        protocol.set(Protocol.CHANNEL,f);decoder.clear();resetSignal();lastEvent="";SystemClock.sleep(180);
        int read=protocol.get16(Protocol.G_CHANNEL);if(!Protocol.validFreq(read,hw))throw new IOException("Unexpected channel "+read);
        freq=read;if(read==f)setStatus(R.string.tune_complete,3000);else setStatus(R.string.tune_readback,3000,Protocol.mhz(f),Protocol.mhz(read));if(!scanning){if(changed)applyAudio();remember();armSignalAfterTune();}
    }
    private void navigate(boolean up)throws IOException{
        if(mode==RadioStore.MANUAL){int n=freq+(up?1:-1)*Protocol.STEP[spacing];tune(Protocol.clampFreq(n,band));}
        else {Integer f=RadioStore.navigate(store.read(mode),freq,band,up);if(f!=null)tune(f);}
    }
    private void beginSeek(int dir)throws IOException{
        // Same command sequence as the verified manual SEEK. Never start from inside a QUERY transfer.
        try{protocol.query();}catch(IOException ignored){}
        protocol.set(Protocol.SEEK,dir);seekDir=dir;queryErrors=0;seeking=true;lastEvent="";
        seekEarliest=SystemClock.elapsedRealtime()+250;seekDeadline=SystemClock.elapsedRealtime()+18000;decoder.clear();resetSignal();
        setStatus(R.string.seek_active,0);
    }
    private void cancelSeek()throws IOException{
        if(seeking){protocol.set(Protocol.SEEK_STOP,0);seeking=false;if(!captureMode&&signalSchedule.live())signalSchedule.tuned(SystemClock.elapsedRealtime()+100);setStatus(R.string.seek_canceled,3000);}
    }
    private void startScan()throws IOException{
        cancelSeek();scanFound.clear();scanStart=freq;scanMute=muted;
        scanResumeCapture=captureMode;scanRoute=route;
        if(scanResumeCapture){
            muted=true;
            try{restoreDirect();}catch(IOException e){scanResumeCapture=false;muted=scanMute;throw e;}
        }
        scanning=true;scanIterations=0;nextScanAt=0;
        try{muted=true;applyAudio();startScanSegment(band==Protocol.FULL?3:band);}
        catch(IOException e){finishScan(false,true);throw e;}
    }
    private void startScanSegment(int hw)throws IOException{
        scanSegment=hw;scanFirst=true;scanRepeatRetries=0;scanLast=Protocol.LOW[hw];
        tuneHardware(scanLast,hw);nextScanAt=SystemClock.elapsedRealtime()+450;
        setStatus(R.string.scan_active,0,Protocol.displayMhz(freq),scanFound.size());
    }
    private void advanceScan()throws IOException{
        nextScanAt=0;
        if(band==Protocol.FULL&&scanSegment!=0){startScanSegment(Protocol.adjacentHardware(scanSegment,true));return;}
        finishScan(true,false);
    }
    private void finishScan(boolean success,boolean failed)throws IOException{
        if(!scanning)return;
        nextScanAt=0;
        try{if(seeking){cancelSeek();SystemClock.sleep(250);}}catch(IOException e){success=false;failed=true;log("Scan stop: "+e);}
        seeking=false;int target=success&&!scanFound.isEmpty()?scanFound.first():scanStart;
        // The hardware can remain noisy after a scan even when CHANNEL readback looks valid.
        // Reinitialize normal FM internally (the user confirmed manual OFF/ON recovers it).
        try{restoreAfterScan(target);}
        catch(IOException e){
            log("Scan restore retry: "+e);success=false;failed=true;
            try{restoreAfterScan(scanStart);}catch(IOException x){log("Scan recovery failed: "+x);try{protocol.set(Protocol.POWER,0);}catch(Exception ignored){}power=false;releaseUsb();abandonFocus();}
        }
        scanning=false;queryErrors=0;
        boolean resume=scanResumeCapture,resumeFailed=false;scanResumeCapture=false;
        if(power&&resume){
            muted=scanMute;
            try{enterCapture(scanRoute,false);}catch(IOException e){if(power)captureFailure(e.toString());else setStatus(e.getMessage(),5000);resumeFailed=true;}
        }
        if(power)armSignalAfterTune();
        if(success){store.replacePresets(scanFound);mode=RadioStore.PRESETS;}
        remember();if(!resumeFailed)setStatus(success?R.string.scan_done:failed?R.string.scan_failed:R.string.scan_canceled,3000,scanFound.size());
    }
    private void restoreAfterScan(int target)throws IOException{
        try{protocol.set(Protocol.MUTE,1);protocol.set(Protocol.SEEK_STOP,0);}catch(IOException e){log("Scan stop before restart: "+e);}
        protocol.set(Protocol.POWER,0);SystemClock.sleep(200);
        if(protocol.get8(Protocol.G_POWER)!=0)throw new IOException("FM OFF recovery not confirmed");
        protocol.set(Protocol.POWER,1);SystemClock.sleep(200);
        if(protocol.get8(Protocol.G_POWER)==0)throw new IOException("FM ON recovery not confirmed");
        protocol.set(Protocol.MUTE,1);protocol.set(Protocol.VOLUME,0);
        configureBand(band,spacing,target);tune(target);
        if(freq!=target)throw new IOException("Scan recovery channel mismatch");
        protocol.set(Protocol.MONO,mono?1:0);protocol.set(Protocol.RDS,rds?1:0);
        muted=scanResumeCapture||scanMute;applyAudio();
    }
    private int seekReadback(Protocol.Event e)throws IOException{
        int read=protocol.get16(Protocol.G_CHANNEL);
        if(read!=e.frequency){SystemClock.sleep(180);read=protocol.get16(Protocol.G_CHANNEL);}
        return read;
    }
    private void seekEvent(Protocol.Event e)throws IOException{
        if(!seeking||SystemClock.elapsedRealtime()<seekEarliest)return;
        // Manual completion and scan completion share event decode and hardware readback.
        seeking=false;
        if(!scanning&&band!=Protocol.FULL){
            // Preserve v0.2.0's working single-band manual SEEK behavior.
            if(e.success&&Protocol.validFreq(e.frequency,band)){freq=protocol.get16(Protocol.G_CHANNEL);if(!Protocol.validFreq(freq,band))freq=e.frequency;remember();}setStatus(e.success?R.string.seek_found:R.string.seek_failed,3000);return;
        }
        int read=e.success?seekReadback(e):-1;
        if(!scanning){
            if(band==Protocol.FULL){
                boolean up=seekDir==1;
                if(!e.success||!Protocol.validFreq(read,hardwareBand)||read<Protocol.segmentLow(hardwareBand)||read>Protocol.segmentHigh(hardwareBand)||(seekHops==0&&(up?read<=seekOrigin:read>=seekOrigin))){
                    if(++seekHops<=3){int hw=Protocol.adjacentHardware(hardwareBand,up);int start=up?Protocol.segmentLow(hw):Math.min(Protocol.HIGH[hw],Protocol.segmentHigh(hw)+1);int step=Protocol.STEP[spacing];start=up?start:Protocol.LOW[hw]+((start-Protocol.LOW[hw])/step)*step;tuneHardware(start,hw);beginSeek(seekDir);return;}
                    tune(seekOrigin);setStatus(R.string.seek_failed,3000);return;
                }
            }
            if(e.success&&Protocol.validFreq(e.frequency,band)){freq=Protocol.validFreq(read,band)?read:e.frequency;remember();}setStatus(e.success?R.string.seek_found:R.string.seek_failed,3000);return;
        }
        if(!e.success){advanceScan();return;}
        if(!Protocol.validFreq(e.frequency,scanSegment)||read!=e.frequency){log("Scan readback mismatch event="+e.frequency+" read="+read);finishScan(false,true);return;}
        int f=read;StationRules.ScanStep step=StationRules.scanStep(scanSegment,scanLast,scanFirst,scanRepeatRetries,f);
        if(step==StationRules.ScanStep.RETRY){
            // An immediate duplicate may be a stale SEEK event. Re-arm once instead of committing a one-station scan.
            scanRepeatRetries++;protocol.set(Protocol.SEEK_STOP,0);tuneHardware(scanLast,scanSegment);nextScanAt=SystemClock.elapsedRealtime()+600;return;
        }
        if(Protocol.validFreq(f,band))scanFound.add(f);
        freq=f;scanIterations++;
        if(step==StationRules.ScanStep.COMPLETE){advanceScan();return;}
        if(scanIterations>1000){finishScan(false,true);return;}
        scanFirst=false;scanRepeatRetries=0;scanLast=f;
        // Restore a stable tuned state between seeks, then arm the next manual-style SEEK from poll().
        tuneHardware(f,scanSegment);nextScanAt=SystemClock.elapsedRealtime()+450;
        setStatus(R.string.scan_active,0,Protocol.displayMhz(freq),scanFound.size());
    }
    private void armSignalAfterTune(){
        long now=SystemClock.elapsedRealtime();
        if(captureMode){captureSignal.arm(freq,now);queryErrors=0;signalDiagnostics="Record Mode: waiting for tune/seek RSSI snapshot. Live register access unavailable.";}
        else signalSchedule.tuned(now+100);
    }
    private void resetSignal(){
        strength=-1;signalReading.reset();signalSchedule.reset();captureSignal.reset();signalDiagnostics="RSSI source: Unavailable";lastRssiBytes="Unavailable";lastRegisterRssi=null;statusRegister="Unavailable";rssiReadFailed=false;
    }
    /** On the same USB worker; no extra GET while scan/seek is in progress. */
    private void acceptSignalEvent(Protocol.Event e,boolean seek){
        if(!power||scanning||seeking)return;
        if(captureMode){
            if(e.type==0&&!seek)return;
            long now=SystemClock.elapsedRealtime();
            if(captureSignal.accept(e,now)){
                signalReading.snapshot(e.strength,e.type==0?"SEEK":"TUNE",now);
                strength=signalReading.raw();
                signalDiagnostics="Record Mode: live register access rejected by hardware. Tune/seek snapshot only (5 s).\n"
                    +signalReading.diagnostics(now)+"\nRegister / GET / Test Mode: skipped.";
                log("RSSI source="+signalReading.source()+" raw="+strength);
            }
            return;
        }
        if((e.type==1||seek&&e.type==0)&&e.success&&e.frequency==freq)
            signalReading.query(e.strength,e.type==0?"SEEK":"TUNE",SystemClock.elapsedRealtime());
        else if(e.type==2&&rds&&e.error==0)
            signalReading.query(e.strength,"RDS",SystemClock.elapsedRealtime());
    }
    private String readOptionalRegister(int address){
        try{return TunerDiagnostics.format(address,protocol.readRegister(address));}
        catch(IOException e){return String.format(Locale.US,"0x%02X: unavailable (%s)",address,e.getMessage());}
    }
    private void dumpRegisters()throws IOException{
        StringBuilder dump=new StringBuilder("Read-only FM IC registers (0x00–0x0F); RTC6226 candidate, IC not confirmed.\n");
        try{
            tunerDiagnostics.read(()->{
                for(int a=0;a<=15;a++){
                    // Reuse the last RSSI sample: never add an extra RSSI read.
                    if(a==0x0b)dump.append(lastRegisterRssi==null?"0x0B: not sampled":"Cached "+TunerDiagnostics.format(a,lastRegisterRssi));
                    else dump.append(readOptionalRegister(a));
                    dump.append('\n');
                }
                return null;
            });
        }finally{registerDump=dump.toString();log(registerDump);}
    }
    private boolean readSignal(){
        if(captureMode)return false; // Defensive: never issue Test Mode or RSSI GET in Record Mode.
        long started=SystemClock.elapsedRealtime();
        int old=strength,oldLevel=signalReading.level(),direct=-1;
        String oldSource=signalReading.source();
        boolean actualRegister=false;
        if(tunerDiagnostics!=null&&started>=registerRetryAt){
            try{
                byte[] reg=tunerDiagnostics.read(()->{
                    byte[] bytes=protocol.readRegister(0x0b);
                    // Optional identity/status metadata, never mislabel the IC or stereo bit.
                    if(!idAttempted){
                        idAttempted=true;
                        idRegisters=readOptionalRegister(0)+"\n"+readOptionalRegister(1);
                        log("FM IC candidate: RichWave RTC6226 (unconfirmed)\n"+idRegisters);
                    }
                    statusRegister=readOptionalRegister(0x0a);
                    return bytes;
                });
                lastRegisterRssi=reg;signalReading.register(TunerDiagnostics.rssi(reg),started);
                actualRegister=true;
                if(registerReadFailed)log("Register RSSI recovered");registerReadFailed=false;
            }catch(IOException e){
                if(!registerReadFailed)log("Register RSSI unavailable: "+e);lastRegisterRssi=null;statusRegister="Unavailable";
                registerReadFailed=true;registerRetryAt=SystemClock.elapsedRealtime()+5000;
            }
        }
        if(!actualRegister){
            lastRegisterRssi=null;statusRegister="Unavailable";
            try{
                if(tunerDiagnostics!=null&&tunerDiagnostics.needsDisable())tunerDiagnostics.cleanup();
                byte[] bytes=protocol.get(Protocol.G_RSSI);direct=Protocol.u8(bytes[0]);lastRssiBytes=Protocol.hex(bytes);
                if(rssiReadFailed)log("RSSI GET recovered");rssiReadFailed=false;
            }catch(Exception e){lastRssiBytes="Unavailable";if(!rssiReadFailed)log("RSSI GET: "+e);rssiReadFailed=true;}
            signalReading.sample(direct,SystemClock.elapsedRealtime());
        }else lastRssiBytes="Not used (register preferred)";
        long now=SystemClock.elapsedRealtime();
        strength=signalReading.raw();
        signalDiagnostics="Live signal strength: "+(signalSchedule.live()?"ON":"OFF (tune only)")+"\n"
            +signalReading.diagnostics(now)+"\nRegister 0x0B bytes: "+(lastRegisterRssi==null?"Unavailable":Protocol.hex(lastRegisterRssi))
            +"\nGET bytes: "+lastRssiBytes+"\nStatus register: "+statusRegister
            +"\nFM IC candidate: RichWave RTC6226 (unconfirmed)\n"+idRegisters
            +"\nBand: "+Protocol.displayMhz(Protocol.LOW[band])+"–"+Protocol.displayMhz(Protocol.HIGH[band])+" MHz"
            +"\nTest mode: "+(tunerDiagnostics!=null&&tunerDiagnostics.needsDisable()?"OFF not confirmed":"OFF requested");
        if(!oldSource.equals(signalReading.source())||old<0&&strength>=0)log("RSSI source="+signalReading.source()+" raw="+strength);
        signalSchedule.sampled(started,now);
        return old!=strength||oldLevel!=signalReading.level();
    }
    private void refresh()throws IOException{
        freq=protocol.get16(Protocol.G_CHANNEL);if(!Protocol.validFreq(freq,band))freq=Protocol.clampFreq(freq,band);
        try{mono=protocol.get8(Protocol.G_MONO)!=0;rds=protocol.get8(Protocol.G_RDS)!=0;}catch(IOException e){log("Optional GET: "+e);}
        remember();
    }
    private boolean acquireFocus(){
        if(focusHeld)return true;
        int result;
        if(Build.VERSION.SDK_INT>=26){
            focusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setOnAudioFocusChangeListener(focusListener,main).setWillPauseWhenDucked(true).build();
            result=audio.requestAudioFocus(focusRequest);
        }else result=audio.requestAudioFocus(focusListener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN);
        focusHeld=result==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;return focusHeld;
    }
    private void abandonFocus(){
        if(focusHeld){if(Build.VERSION.SDK_INT>=26&&focusRequest!=null)audio.abandonAudioFocusRequest(focusRequest);else audio.abandonAudioFocus(focusListener);}
        focusHeld=focusPaused=ducked=false;focusRequest=null;
    }
    private void focusChange(int change){
        if(!standard||!power||closing)return;
        try{
            if(change==AudioManager.AUDIOFOCUS_LOSS){powerOff();setStatus(R.string.focus_paused,0);}
            else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){focusPaused=true;applyAudio();setStatus(R.string.focus_paused,0);}
            else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){ducked=true;applyAudio();setStatus(R.string.focus_ducked,0);}
            else if(change==AudioManager.AUDIOFOCUS_GAIN){focusPaused=ducked=false;applyAudio();setStatus(R.string.fm_playing,0);}
        }catch(Exception e){log("Focus transition: "+e);}
        publish();
    }
    private int systemVolume(){int max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);int cur=audio.getStreamVolume(AudioManager.STREAM_MUSIC);return max>0?Math.round(cur*15f/max):0;}
    private void tryApplyAudio(){try{applyAudio();}catch(IOException e){log("Audio apply: "+e);}}
    private void applyAudio()throws IOException{
        if(!power||protocol==null)return;
        boolean silence=muted||focusPaused;
        int level=standard?systemVolume():volume;lastSystemVolume=systemVolume();
        if(ducked)level=Math.round(level*.25f);
        if(captureMode){if(bridge!=null){bridge.setMuted(silence);bridge.setGain(monitorGain(androidPlayback||standard?(ducked?.25f:1f):level/15f));}return;}
        protocol.set(Protocol.VOLUME,level);
        int actual=readEnum(Protocol.G_VOLUME,16);if(!standard&&!ducked)volume=actual;
        protocol.set(Protocol.MUTE,silence?1:0);
        if((protocol.get8(Protocol.G_MUTE)!=0)!=silence)throw new IOException("Mute readback mismatch");
    }
    private float monitorGain(float base){return PlaybackPolicy.useMonitorGain(androidPlayback,route!=DIRECT)?base*(float)Math.pow(10,clamp(prefs.getInt("monitor_db",-6),-18,0)/20.0):base;}
    private AudioDeviceInfo chooseOutput(int id)throws IOException{
        if(id==DIRECT){AudioDeviceInfo d=AudioBridge.findUsb(audio,AudioManager.GET_DEVICES_OUTPUTS);if(d==null)throw new IOException("USB output unavailable or ambiguous");return d;}
        for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS))if(d.getId()==id)return d;
        throw new IOException("Selected output disconnected");
    }
    private void changePlayback(boolean android)throws IOException{
        if(scanning||seeking||recording||recordPending)throw new IOException(tr(R.string.busy));
        if(androidPlayback==android)return;
        androidPlayback=android;
        prefs.edit().putInt("playback_mode",android?1:0).apply();
        if(!power)return;
        try{
            if(android){if(!captureMode)enterCapture(DIRECT,false);else applyAudio();}
            else if(captureMode&&route==DIRECT)restoreDirect();else if(captureMode)applyAudio();
        }catch(IOException e){if(power&&androidPlayback)captureFailure(e.toString());throw e;}
    }
    private void changeRoute(int id)throws IOException{
        if(scanning||seeking)throw new IOException(tr(R.string.audio_route_busy));
        // Android Audio retains the PCM bridge even when returning to USB headphones.
        if(captureMode&&bridge!=null&&PlaybackPolicy.requiresCapture(androidPlayback,id!=DIRECT,recording||recordPending)){
            AudioDeviceInfo out=chooseOutput(id);bridge.changeOutput(out);route=id;applyAudio();setStatus(R.string.route_changed,3000);return;
        }
        if(id==DIRECT){
            if(androidPlayback){if(!captureMode)enterCapture(DIRECT,false);}
            else if(captureMode)restoreDirect();
            setStatus(R.string.route_changed,3000);return;
        }
        enterCapture(id,false);
    }
    private void beginRecording()throws IOException{
        if(recording||recordPending)return;
        if(scanning||seeking)throw new IOException(tr(R.string.busy));
        bitrate=prefs.getInt("bitrate",192);recordPending=true;
        try{
            if(captureMode&&bridge!=null){bridge.startRecording(freq,bitrate);}
            else enterCapture(DIRECT,true);
        }catch(IOException e){recordPending=false;throw e;}
    }
    private void stopRecording(){
        if(bridge!=null){boolean pendingOnly=recordPending&&!recording;bridge.stopRecording();if(pendingOnly&&PlaybackPolicy.restoreAfterRecording(androidPlayback,route!=DIRECT))try{restoreDirect();}catch(IOException e){log("Cancel recording: "+e);}}
    }
    private void enterCapture(int id,boolean record)throws IOException{
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)throw new IOException(tr(R.string.capture_permission));
        try{
            protocol.set(Protocol.MUTE,1);protocol.set(Protocol.POWER,0);
            if(protocol.get8(Protocol.G_POWER)!=0)throw new IOException("Normal FM did not turn off");
            protocol.set(Protocol.RECORD,1);SystemClock.sleep(200);
            if(protocol.get8(Protocol.G_RECORD)==0)throw new IOException("Recording mode readback OFF");
            captureMode=true;protocol.set(Protocol.VOLUME,15);configureBand(band,spacing,freq);tune(freq);
            try{protocol.set(Protocol.MONO,mono?1:0);protocol.set(Protocol.RDS,rds?1:0);}catch(IOException e){log("Capture mono/RDS: "+e);}
            try{protocol.set(Protocol.MUTE,0);}catch(IOException e){log("Capture mute: "+e);}
            startBridge(id,record);
        }catch(Exception e){
            if(androidPlayback){try{powerOff();}catch(Exception x){log("Capture shutdown: "+x);}}else try{restoreDirect();}catch(Exception x){log("Capture rollback: "+x);power=false;releaseUsb();abandonFocus();}
            throw new IOException(tr(androidPlayback?R.string.android_audio_failed:R.string.capture_failed,e.getMessage()),e);
        }
    }
    private void startBridge(int id,boolean record)throws IOException{
        AudioDeviceInfo in=AudioBridge.findUsb(audio,AudioManager.GET_DEVICES_INPUTS),out=chooseOutput(id);
        if(in==null)throw new IOException("USB capture input unavailable or ambiguous");
        route=id;int token=++generation;
        bridge=new AudioBridge(this,in,out,new AudioBridge.Listener(){
            private void post(Runnable r){worker.post(()->{if(token==generation&&!closing)r.run();});}
            public void ready(){post(()->{setStatus(R.string.route_changed,3000);tryApplyAudio();publish();});}
            public void error(String msg){post(()->captureFailure(msg));}
            public void recording(boolean a){post(()->{recording=a;recordPending=false;publish();});}
            public void saved(String name){log("Recording saved: "+name);post(()->{recordName=name;if(PlaybackPolicy.restoreAfterRecording(androidPlayback,route!=DIRECT)){try{restoreDirect();}catch(Exception e){log("Restore: "+e);}}setStatus(R.string.recording_saved,3000,name);publish();});}
            public void recordingError(String msg){log("Recording error "+msg);post(()->{recording=recordPending=false;if(PlaybackPolicy.restoreAfterRecording(androidPlayback,route!=DIRECT)){try{restoreDirect();}catch(Exception e){log("Restore: "+e);}}setStatus(R.string.recording_failed,3000,msg);publish();});}
        });
        bridge.setMuted(muted||focusPaused);bridge.setGain(monitorGain(androidPlayback||standard?1f:volume/15f));
        if(record)bridge.startRecording(freq,bitrate);bridge.start();
    }
    private void captureFailure(String msg){
        log("PCM: "+msg);
        if(androidPlayback){try{powerOff();}catch(Exception e){log("Capture shutdown: "+e);}setStatus(R.string.android_audio_failed,5000,msg);}
        else{try{restoreDirect();}catch(Exception e){log("Restore direct: "+e);power=false;releaseUsb();abandonFocus();}setStatus(R.string.capture_failed,3000,msg);}
        publish();
    }
    private void stopBridge(){generation++;AudioBridge b=bridge;bridge=null;if(b!=null)b.stop();recording=recordPending=false;}
    private void restoreDirect()throws IOException{
        stopBridge();route=DIRECT;
        try{
            if(protocol.get8(Protocol.G_RECORD)!=0){protocol.set(Protocol.RECORD,0);if(protocol.get8(Protocol.G_RECORD)!=0)throw new IOException("Recording mode did not turn off");}
            captureMode=false;
            if(protocol.get8(Protocol.G_POWER)==0){protocol.set(Protocol.POWER,1);SystemClock.sleep(200);}
            if(protocol.get8(Protocol.G_POWER)==0)throw new IOException("FM ON failed");
            protocol.set(Protocol.MUTE,1);protocol.set(Protocol.VOLUME,0);configureBand(band,spacing,freq);tune(freq);
            protocol.set(Protocol.MONO,mono?1:0);try{protocol.set(Protocol.RDS,rds?1:0);}catch(IOException ignored){}
            applyAudio();
        }catch(IOException e){power=false;captureMode=false;releaseUsb();abandonFocus();throw e;}
    }
    private final Runnable poll=new Runnable(){public void run(){
        if(closing||!active)return;
        if(sleepDeadline>0&&SystemClock.elapsedRealtime()>=sleepDeadline){end(R.string.timer_expired,true,true);return;}
        if(power&&protocol!=null){
            if(standard&&systemVolume()!=lastSystemVolume)tryApplyAudio();
            if(seeking&&SystemClock.elapsedRealtime()>seekDeadline){try{if(scanning)finishScan(false,true);else{cancelSeek();setStatus(R.string.seek_timeout,3000);}}catch(IOException e){log("Seek timeout: "+e);}publish();}
            if(scanning&&!seeking&&nextScanAt>0&&SystemClock.elapsedRealtime()>=nextScanAt){
                nextScanAt=0;try{beginSeek(1);setStatus(R.string.scan_active,0,Protocol.displayMhz(freq),scanFound.size());}catch(IOException e){log("Scan next: "+e);try{finishScan(false,true);}catch(Exception x){log("Scan recovery: "+x);}}publish();
            }
            if(queryErrors<3&&(!scanning||seeking)&&(!seeking||SystemClock.elapsedRealtime()>=seekEarliest)){
                try{
                    Protocol.Event e=protocol.query();
                    if(e.type==0&&seeking&&SystemClock.elapsedRealtime()>=seekEarliest){
                        boolean wasScan=scanning;log("SEEK RESULT "+e.raw);try{seekEvent(e);if(!wasScan&&!scanning&&!seeking&&(e.success&&freq==e.frequency||!captureMode&&signalSchedule.live()))armSignalAfterTune();}catch(IOException x){log("Seek/scan readback: "+x);if(scanning)finishScan(false,true);else{seeking=false;if(!captureMode&&signalSchedule.live())signalSchedule.tuned(SystemClock.elapsedRealtime()+100);setStatus(R.string.seek_failed,3000);}}acceptSignalEvent(e,true);publish();
                    }else if(!e.raw.equals(lastEvent)){
                        acceptSignalEvent(e,false);
                        if(e.type==2&&rds&&e.error==0){decoder.accept(e.blocks);}
                        lastEvent=e.raw;publish();
                    }
                    queryErrors=0;
                }catch(Exception e){log("QUERY: "+e);if(++queryErrors>=3){if(scanning){try{finishScan(false,true);}catch(Exception ignored){}setStatus(R.string.scan_failed,3000);}else{setStatus(R.string.command_failed,3000,"QUERY failed");}publish();}}
            }
        }
        if(power&&protocol!=null&&!scanning&&!seeking){
            long now=SystemClock.elapsedRealtime();
            if(captureMode){
                if(captureSignal.expire(now)){
                    strength=-1;signalReading.reset();signalDiagnostics="Record Mode: tune snapshot expired or unavailable.";publish();
                }
            }else{
                if(signalSchedule.expire(now)){
                    strength=-1;signalReading.reset();signalDiagnostics+="\nIndicator hidden (5 s elapsed).";publish();
                }
                if(signalSchedule.due(now)&&readSignal())publish();
            }
        }
        if(sleepDeadline>0)publish();
        long delay=scanning||seeking||rds?200:700;
        if(power&&protocol!=null&&!scanning&&!seeking){
            long deadline=captureMode?captureSignal.deadline():signalSchedule.deadline();
            if(deadline!=SignalSchedule.NEVER)delay=Math.min(delay,Math.max(1,deadline-SystemClock.elapsedRealtime()));
        }
        worker.postDelayed(this,delay);
    }};
    private void end(int res,boolean sendOff,boolean exit){
        String msg=tr(res);
        if(closing)return;closing=true;exiting=exit;sleepDeadline=0;worker.removeCallbacks(poll);worker.removeCallbacks(clearTransientStatus);
        if(sendOff&&power){try{powerOff();}catch(Exception e){log("Shutdown: "+e);msg+=" ("+e.getMessage()+")";}}
        else{stopBridge();releaseUsb();abandonFocus();power=false;captureMode=false;}
        scanning=seeking=false;nextScanAt=0;
        active=false;busy=false;status=msg;statusRes=msg.equals(tr(res))?res:0;statusArgs=new Object[0];updateWake();publish();if(Build.VERSION.SDK_INT>=24)stopForeground(STOP_FOREGROUND_REMOVE);else stopForeground(true);stopSelf();
    }
    @Override public void onDestroy(){
        if(prefs!=null)prefs.unregisterOnSharedPreferenceChangeListener(languageListener);
        try{unregisterReceiver(detach);}catch(Exception ignored){}
        if(worker!=null)worker.post(()->{if(!closing)end(R.string.session_ended,true,false);if(media!=null){media.release();media=null;}thread.quitSafely();});
        super.onDestroy();
    }
}
