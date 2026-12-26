package com.terraincognitakr.sec.usbc.fmtuner;

import android.content.*;
import android.media.*;
import android.media.audiofx.AudioEffect;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** An explicitly routed USB PCM bridge. Never records or plays samples until USB
 * routing has been verified. The EO-IC100 recording-mode PCM source is experimental. */
final class AudioBridge {
    interface Listener {
        void ready(); void error(String msg); void recording(boolean active);
        void saved(String name); void recordingError(String msg);
    }
    private final Context context;
    private final AudioManager audio;
    private final AudioDeviceInfo input;
    private volatile AudioDeviceInfo output;
    private final Listener listener;
    private volatile boolean running=true,muted;
    private volatile float gain=1f;
    private volatile RecordingJob recordingJob;
    private volatile String playbackFailure;
    private final ArrayBlockingQueue<byte[]> playbackQueue=new ArrayBlockingQueue<>(8);
    private Thread playbackThread;
    private volatile int captureChannels=2;
    private volatile AudioRecord recorder;
    private Thread thread;
    AudioBridge(Context c,AudioDeviceInfo i,AudioDeviceInfo o,Listener l){
        context=c.getApplicationContext();audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);input=i;output=o;listener=l;
    }
    void start(){thread=new Thread(this::loop,"fm-pcm");thread.start();}
    void changeOutput(AudioDeviceInfo device){output=device;}
    void setMuted(boolean mute){muted=mute;}
    void setGain(float value){gain=Math.max(0,Math.min(1,value));}
    synchronized void startRecording(int f,int b)throws IOException{
        if(!running||recordingJob!=null)throw new IOException("Recording already active or bridge stopped");
        RecordingJob job=new RecordingJob(f,b);recordingJob=job;job.thread.start();
    }
    synchronized void stopRecording(){RecordingJob job=recordingJob;if(job!=null)job.closeInput();}
    void stop(){
        running=false;stopRecording();
        AudioRecord r=recorder;if(r!=null)try{r.stop();}catch(Exception ignored){}
        join(thread,3500);
    }
    private static void join(Thread t,long timeout){
        if(t!=null&&t!=Thread.currentThread())try{t.join(timeout);}catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
    private void stopForPlaybackError(Exception error){
        playbackFailure=error.toString();running=false;
        AudioRecord r=recorder;if(r!=null)try{r.stop();}catch(Exception ignored){}
    }
    static boolean usb(AudioDeviceInfo d){return d!=null&&(d.getType()==AudioDeviceInfo.TYPE_USB_DEVICE||d.getType()==AudioDeviceInfo.TYPE_USB_HEADSET||d.getType()==AudioDeviceInfo.TYPE_USB_ACCESSORY);}
    static AudioDeviceInfo findUsb(AudioManager m,int direction){
        AudioDeviceInfo found=null,onlyUsb=null;int usbCount=0;
        for(AudioDeviceInfo d:m.getDevices(direction)){
            if(!usb(d))continue;
            usbCount++;onlyUsb=d;
            String name=String.valueOf(d.getProductName()).toLowerCase(Locale.US);
            if(!name.contains("samsung")&&!name.contains("earphone"))continue;
            if(found!=null)return null;
            found=d;
        }
        return found!=null?found:usbCount==1?onlyUsb:null;
    }
    private void loop(){
        AudioRecord rec=null;AudioTrack track=null;
        boolean verified=false;int effectSession=0;AudioDeviceInfo selectedOutput=output;
        try{
            int rate=48000,channels=2,mask=AudioFormat.CHANNEL_IN_STEREO;
            // Prefer advertised PCM modes; fallback to mono when stereo is unavailable.
            Exception last=null;
            for(int ch:new int[]{2,1}){
                mask=ch==2?AudioFormat.CHANNEL_IN_STEREO:AudioFormat.CHANNEL_IN_MONO;
                int size=AudioRecord.getMinBufferSize(rate,mask,AudioFormat.ENCODING_PCM_16BIT);
                if(size<=0)continue;
                try{
                    AudioRecord r=new AudioRecord(MediaRecorder.AudioSource.DEFAULT,rate,mask,AudioFormat.ENCODING_PCM_16BIT,Math.max(size*2,8192));
                    if(r.getState()!=AudioRecord.STATE_INITIALIZED||!r.setPreferredDevice(input)){r.release();continue;}
                    rec=r;channels=ch;break;
                }catch(Exception e){last=e;}
            }
            if(rec==null)throw new IOException("Cannot initialize USB AudioRecord"+(last==null?"":": "+last));
            recorder=rec;captureChannels=channels;if(!running)return;
            int outMask=channels==2?AudioFormat.CHANNEL_OUT_STEREO:AudioFormat.CHANNEL_OUT_MONO;
            int min=AudioTrack.getMinBufferSize(rate,outMask,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("Unsupported PCM playback format");
            track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setChannelMask(outMask).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(min*2,8192)).setTransferMode(AudioTrack.MODE_STREAM).build();
            if(track.getState()!=AudioTrack.STATE_INITIALIZED||!track.setPreferredDevice(selectedOutput))throw new IOException("Cannot select audio output");
            if(!running)return;rec.startRecording();track.setVolume(0f);track.play();
            byte[] data=new byte[4096];long deadline=SystemClock.elapsedRealtime()+3000;
            while(running&&!verified){
                int n=rec.read(data,0,data.length,AudioRecord.READ_BLOCKING);
                if(n<0)throw new IOException("AudioRecord read="+n);
                AudioDeviceInfo in=rec.getRoutedDevice();
                if(in!=null&&in.getId()!=input.getId())throw new IOException("Input routed to a different device; no audio retained");
                if(n>0&&in!=null&&usb(in)){
                    // Prime the output with silence, not unverified PCM.
                    Arrays.fill(data,0,n,(byte)0);int w=track.write(data,0,n,AudioTrack.WRITE_NON_BLOCKING);if(w<0)throw new IOException("AudioTrack write="+w);
                    AudioDeviceInfo routed=track.getRoutedDevice();
                    if(routed!=null&&routed.getId()!=selectedOutput.getId())throw new IOException("Requested output not selected by Android");
                    verified=routed!=null&&routed.getId()==selectedOutput.getId();
                }
                if(SystemClock.elapsedRealtime()>deadline&&!verified)throw new IOException("USB input/output route could not be verified");
            }
            if(!running)return;
            effectSession=track.getAudioSessionId();
            RadioService.log("PCM bridge ready: 48000 Hz / "+channels+" ch / input "+input.getId()+" / output "+selectedOutput.getId()+" / audio session "+effectSession);
            announceEffectSession(effectSession,true);
            final AudioTrack playback=track;
            final AudioDeviceInfo initialOutput=selectedOutput;
            playbackThread=new Thread(()->playLoop(playback,initialOutput),"fm-playback");
            playbackThread.start();
            listener.ready();
            long dropped=0;
            while(running){
                int n=rec.read(data,0,data.length,AudioRecord.READ_BLOCKING);
                if(!running)break;
                if(n<=0){if(n<0)throw new IOException("AudioRecord read="+n);continue;}
                AudioDeviceInfo in=rec.getRoutedDevice();
                if(in==null||in.getId()!=input.getId())throw new IOException("USB audio input changed");
                byte[] pcm=Arrays.copyOf(data,n);
                RecordingJob job=recordingJob;
                if(job!=null)job.offer(pcm); // Recording and playback never mutate the shared PCM.
                if(!playbackQueue.offer(pcm)){
                    playbackQueue.poll();playbackQueue.offer(pcm);
                    if(++dropped==1||dropped%100==0)RadioService.log("PCM playback backlog: dropped "+dropped+" buffers");
                }
            }
        }catch(Exception e){if(running)listener.error(e.toString());}
        finally{
            running=false;
            RecordingJob job=recordingJob;
            if(job!=null)job.closeInput();
            if(playbackFailure!=null)listener.error(playbackFailure);
            recorder=null;if(rec!=null){try{rec.stop();}catch(Exception ignored){}rec.release();}
            join(playbackThread,3000);
            if(effectSession>0)announceEffectSession(effectSession,false);
            if(track!=null){try{track.stop();}catch(Exception ignored){}track.release();}
            if(job!=null)join(job.thread,8000);
        }
    }
    private void announceEffectSession(int session,boolean open){
        if(session<=0)return;
        try{
            context.sendBroadcast(new Intent(open?AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION:AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION,session)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME,context.getPackageName())
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE,AudioEffect.CONTENT_TYPE_MUSIC));
        }catch(RuntimeException e){RadioService.log("Audio effect session: "+e);}
    }
    /** Bounded playback queue; avoid blocking the USB capture thread on output or disk. */
    private void playLoop(AudioTrack track,AudioDeviceInfo selected){
        long deadline=0;boolean ready=true;
        try{
            while(running){
                AudioDeviceInfo wanted=output;
                if(wanted.getId()!=selected.getId()){
                    track.setVolume(0f);playbackQueue.clear();
                    if(!track.setPreferredDevice(wanted))throw new IOException("Output switch rejected");
                    selected=wanted;deadline=SystemClock.elapsedRealtime()+3000;ready=false;
                }
                AudioDeviceInfo out=track.getRoutedDevice();
                if(out==null||out.getId()!=selected.getId()){
                    track.setVolume(0f);
                    if(ready||SystemClock.elapsedRealtime()>deadline)throw new IOException("USB audio output changed");
                }else{ready=true;}
                byte[] pcm=playbackQueue.poll(50,TimeUnit.MILLISECONDS);
                if(pcm==null)continue;
                if(!ready)pcm=new byte[pcm.length];
                int pos=0;long stall=SystemClock.elapsedRealtime()+1500;
                while(running&&pos<pcm.length){
                    AudioDeviceInfo actual=track.getRoutedDevice();
                    boolean safe=ready&&actual!=null&&actual.getId()==selected.getId()&&output.getId()==selected.getId();
                    track.setVolume(muted||!safe?0f:gain);
                    if(!safe&&ready)break; // never send another non-silent block to an unintended output
                    int w=track.write(pcm,pos,pcm.length-pos,AudioTrack.WRITE_NON_BLOCKING);
                    if(w<0)throw new IOException("AudioTrack write="+w);
                    if(w>0){pos+=w;stall=SystemClock.elapsedRealtime()+1500;}
                    else{if(SystemClock.elapsedRealtime()>stall)throw new IOException("AudioTrack stalled");SystemClock.sleep(4);}
                }
            }
        }catch(Exception e){if(running)stopForPlaybackError(e);}
        finally{try{track.setVolume(0f);}catch(Exception ignored){}}
    }
    /** One encoder thread per recording. On overflow fail the recording instead of silently losing PCM. */
    private final class RecordingJob implements Runnable{
        final int freq,bitrate;
        final ArrayBlockingQueue<byte[]> queue=new ArrayBlockingQueue<>(64);
        final Thread thread;
        private volatile boolean accepting=true;
        private volatile String failure;
        RecordingJob(int f,int b){freq=f;bitrate=b;thread=new Thread(this,"fm-recording");}
        synchronized void offer(byte[] pcm){
            if(!accepting)return;
            if(!queue.offer(pcm)){failure="Recording buffer overflow";accepting=false;}
        }
        synchronized void closeInput(){accepting=false;}
        public void run(){
            Encoder enc=null;String saved=null,err=null;
            try{
                while(accepting||!queue.isEmpty()){
                    if(failure!=null)throw new IOException(failure);
                    byte[] pcm=queue.poll(50,TimeUnit.MILLISECONDS);if(pcm==null)continue;
                    if(enc==null){enc=new Encoder(context,48000,captureChannels,freq,bitrate);listener.recording(true);}
                    enc.feed(pcm,pcm.length);
                }
                if(failure!=null)throw new IOException(failure);
                if(enc!=null)saved=enc.finish();
            }catch(Exception e){err=e.toString();if(enc!=null)enc.abort();}
            finally{
                synchronized(AudioBridge.this){if(recordingJob==this)recordingJob=null;}
                if(saved!=null)listener.saved(saved);
                if(err!=null)listener.recordingError(err);
                listener.recording(false);
            }
        }
    }
    /** AAC-LC encoder, M4A muxer, then publish atomically to the requested public folder. */
    private static final class Encoder {
        final Context c;final int rate,ch;final File temp;final String name;
        MediaCodec codec;MediaMuxer mux;boolean muxStarted,closed;int track=-1;long frames;
        Encoder(Context context,int rate,int ch,int freq,int bitrate)throws Exception{
            c=context;this.rate=rate;this.ch=ch;
            name=new SimpleDateFormat("yyMMdd_HHmmss",Locale.US).format(new Date())+"_"+Protocol.mhz(freq)+".m4a";
            temp=File.createTempFile("fm-aac-",".m4a",c.getCacheDir());
            try{
                MediaFormat fmt=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,rate,ch);
                fmt.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                fmt.setInteger(MediaFormat.KEY_BIT_RATE,bitrate*1000);fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,8192);
                codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
                codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start();
                mux=new MediaMuxer(temp.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            }catch(Exception e){abort();throw e;}
        }
        void feed(byte[] pcm,int n)throws Exception{
            int pos=0,frameBytes=ch*2;
            if(n%frameBytes!=0)throw new IOException("Unaligned capture");
            while(pos<n){
                int id=codec.dequeueInputBuffer(10000);
                if(id<0){drain(false);id=codec.dequeueInputBuffer(30000);if(id<0)throw new IOException("AAC input stalled");}
                java.nio.ByteBuffer b=codec.getInputBuffer(id);b.clear();int len=Math.min(n-pos,b.remaining());len-=len%frameBytes;
                if(len<=0)throw new IOException("AAC buffer too small");
                b.put(pcm,pos,len);codec.queueInputBuffer(id,0,len,frames*1000000L/rate,0);frames+=len/frameBytes;pos+=len;drain(false);
            }
        }
        boolean drain(boolean eos)throws Exception{
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();long deadline=SystemClock.elapsedRealtime()+2500;
            do{
                int id=codec.dequeueOutputBuffer(info,eos?10000:0);
                if(id==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){if(muxStarted)throw new IOException("AAC format changed twice");track=mux.addTrack(codec.getOutputFormat());mux.start();muxStarted=true;}
                else if(id>=0){
                    java.nio.ByteBuffer b=codec.getOutputBuffer(id);
                    if((info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0&&info.size>0){
                        if(!muxStarted)throw new IOException("AAC output before format");
                        b.position(info.offset);b.limit(info.offset+info.size);mux.writeSampleData(track,b,info);
                    }
                    boolean end=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;codec.releaseOutputBuffer(id,false);if(end)return true;
                }else if(!eos)return false;
            }while(!eos||SystemClock.elapsedRealtime()<deadline);
            return false;
        }
        String finish()throws Exception{
            if(frames==0)throw new IOException("No PCM received");
            int id=codec.dequeueInputBuffer(50000);if(id<0){drain(false);id=codec.dequeueInputBuffer(50000);}
            if(id<0)throw new IOException("AAC EOS stalled");
            codec.queueInputBuffer(id,0,0,frames*1000000L/rate,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            if(!drain(true)||!muxStarted)throw new IOException("AAC output incomplete");
            mux.stop();mux.release();mux=null;codec.stop();codec.release();codec=null;closed=true;
            try{return publish();}finally{temp.delete();}
        }
        String publish()throws Exception{
            if(Build.VERSION.SDK_INT>=29){
                ContentResolver r=c.getContentResolver();ContentValues v=new ContentValues();
                v.put(MediaStore.Audio.Media.DISPLAY_NAME,name);v.put(MediaStore.Audio.Media.MIME_TYPE,"audio/mp4");
                v.put(MediaStore.Audio.Media.RELATIVE_PATH,"Recordings/FM/");v.put(MediaStore.Audio.Media.IS_PENDING,1);
                Uri uri=r.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,v);
                if(uri==null)throw new IOException("MediaStore rejected Recordings/FM");
                try{
                    try(OutputStream out=r.openOutputStream(uri);InputStream in=new FileInputStream(temp)){if(out==null)throw new IOException("Cannot open recording");copy(in,out);}
                    ContentValues done=new ContentValues();done.put(MediaStore.Audio.Media.IS_PENDING,0);r.update(uri,done,null,null);
                }catch(Exception e){r.delete(uri,null,null);throw e;}
            }else{
                File dir=new File(Environment.getExternalStorageDirectory(),"Recordings/FM");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create Recordings/FM");
                File dst=new File(dir,name);if(!dst.createNewFile())throw new IOException("Recording filename already exists");
                try(InputStream in=new FileInputStream(temp);OutputStream out=new FileOutputStream(dst)){copy(in,out);}
                catch(Exception e){dst.delete();throw e;}
                MediaScannerConnection.scanFile(c,new String[]{dst.getAbsolutePath()},new String[]{"audio/mp4"},null);
            }
            return name;
        }
        static void copy(InputStream in,OutputStream out)throws IOException{byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
        void abort(){
            if(codec!=null){try{codec.stop();}catch(Exception ignored){}try{codec.release();}catch(Exception ignored){}codec=null;}
            if(mux!=null){try{if(muxStarted)mux.stop();}catch(Exception ignored){}try{mux.release();}catch(Exception ignored){}mux=null;}temp.delete();
        }
    }
}
