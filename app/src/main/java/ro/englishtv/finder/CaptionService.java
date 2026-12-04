package ro.englishtv.finder;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import java.io.*;
import java.util.zip.*;

/** Captures eligible playback from this app only; no microphone, uploads or saved transcripts. */
public class CaptionService extends Service {
    static final String ACTION="ro.englishtv.finder.CAPTION", STOP="ro.englishtv.finder.STOP";
    static final String EXTRA_TOKEN="token";
    static final String PERMISSION="ro.englishtv.finder.INTERNAL_CAPTION";
    private long session;
    private volatile boolean running;
    private volatile AudioRecord recorder;
    private MediaProjection projection;
    private Thread worker;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        @Override public void onStop(){ halt(); stopSelf(); }
    };
    @Override public IBinder onBind(Intent intent){return null;}
    private void send(String kind,String text){ send(kind, text, 0); }
    private void send(String kind,String text,long wordEndNs){
        Intent i=new Intent(ACTION).setPackage(getPackageName()); i.putExtra("kind",kind); i.putExtra("text",text); i.putExtra("wordEndNs",wordEndNs); i.putExtra("session",session); sendBroadcast(i,PERMISSION);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null || STOP.equals(intent.getAction())){halt();stopSelf();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        session=intent.getLongExtra("session",0);
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("captions","Subtitrare live",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,CaptionService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent open=PendingIntent.getActivity(this,2,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n=new Notification.Builder(this,"captions").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("English TV · CC EN").setContentText("Transcriere locală a sunetului TV").setContentIntent(open).addAction(new Notification.Action.Builder(null,"Oprește CC",stop).build()).setOngoing(true).build();
        startForeground(21,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        try{
            Intent token=Build.VERSION.SDK_INT>=33?intent.getParcelableExtra(EXTRA_TOKEN,Intent.class):intent.getParcelableExtra(EXTRA_TOKEN);
            if(token==null)throw new IllegalArgumentException("Lipsește acordul Android");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,token);
            if(projection==null)throw new IllegalStateException("Captura nu a fost autorizată");
            projection.registerCallback(callback,main);
            running=true;send("status","Se pregătește modelul local…");
            worker=new Thread(this::recognize,"local-captions");worker.start();
        }catch(Exception e){send("error","Captura nu a pornit: "+e.getClass().getSimpleName());halt();stopSelf();}
        return START_NOT_STICKY;
    }
    private File modelDirectory() throws IOException {
        File dir=new File(getFilesDir(),"vosk-model-small-en-us-0.15"), marker=new File(dir,".ready");
        if(marker.isFile())return dir;
        // ZIP is packaged at build time from the publisher. Protect extraction paths.
        try(ZipInputStream zip=new ZipInputStream(getAssets().open("model.zip"))){
            ZipEntry entry; byte[] b=new byte[32768]; String root=getFilesDir().getCanonicalPath()+File.separator;
            while((entry=zip.getNextEntry())!=null){
                if(!running)throw new InterruptedIOException("Stopped");
                File out=new File(getFilesDir(),entry.getName());
                if(!out.getCanonicalPath().startsWith(root)||!entry.getName().startsWith(dir.getName()+"/"))throw new IOException("Invalid archive path");
                if(entry.isDirectory()){if(!out.mkdirs()&&!out.isDirectory())throw new IOException("mkdir");}
                else{File parent=out.getParentFile();if(!parent.mkdirs()&&!parent.isDirectory())throw new IOException("mkdir");try(FileOutputStream file=new FileOutputStream(out)){int k;while((k=zip.read(b))!=-1){if(!running)throw new InterruptedIOException("Stopped");file.write(b,0,k);}}}
                zip.closeEntry();
            }
        }
        if(!new File(dir,"am/final.mdl").isFile())throw new IOException("Incomplete model");
        if(!marker.createNewFile()&&!marker.isFile())throw new IOException("Marker");return dir;
    }
    private AudioRecord createRecorder(int rate){
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("Playback capture permission revoked");
        }
        int min=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException("Unsupported audio format");
        AudioPlaybackCaptureConfiguration config=new AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUid(android.os.Process.myUid()).build();
        AudioFormat format=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
        return new AudioRecord.Builder().setAudioPlaybackCaptureConfig(config).setAudioFormat(format).setBufferSizeInBytes(Math.max(min,rate*2)).build();
    }
    private void recognize(){
        AudioRecord ar=null;
        try(Model model=new Model(modelDirectory().getAbsolutePath())){
            if(!running)return;
            int rate=16000;
            try{ar=createRecorder(rate);if(ar.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException();}
            catch(Exception e){if(ar!=null)ar.release();rate=48000;ar=createRecorder(rate);}
            if(ar.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("AudioRecord unavailable");
            recorder=ar;
            try(Recognizer rec=new Recognizer(model,(float)rate)){
                rec.setWords(true);
                rec.setPartialWords(true);
                if(!running)return;ar.startRecording();send("status","CC activ · aștept sunetul TV");
                short[] samples=new short[rate/5];long lastAudio=SystemClock.elapsedRealtime(),lastText=lastAudio;String previous="";boolean warned=false;
                while(running){
                    int count=ar.read(samples,0,samples.length,AudioRecord.READ_BLOCKING);if(count<0){if(running)throw new IOException("Audio read: "+count);break;}if(count==0)continue;
                    long now=SystemClock.elapsedRealtime();long energy=0;for(int i=0;i<count;i++)energy+=Math.abs((int)samples[i]);
                    if(energy/count>8){lastAudio=now;warned=false;}
                    boolean done=rec.acceptWaveForm(samples,count);String json=done?rec.getResult():rec.getPartialResult();String text=new JSONObject(json).optString(done?"text":"partial","").trim();
                    if(!text.isEmpty()&&!text.equals(previous)){long wordEndNs = 0;
                        org.json.JSONArray words = new JSONObject(json).optJSONArray(done ? "result" : "partial_result");
                        AudioTimestamp timestamp = new AudioTimestamp();
                        if (words != null && words.length() > 0
                                && ar.getTimestamp(timestamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                            double end = words.getJSONObject(words.length() - 1).optDouble("end", -1);
                            if (end >= 0) wordEndNs = timestamp.nanoTime
                                    + (long)((end * rate - timestamp.framePosition) * 1_000_000_000.0 / rate);
                        }
                        send("caption",text,wordEndNs);previous=text;lastText=now;}
                    if(now-lastAudio>9000&&!warned){send("status","Nu primesc sunet capturabil. Postul poate bloca transcrierea sau poate fi oprit.");warned=true;}
                    else if(now-lastText>12000&&!warned){send("status","Sunet detectat; aștept vorbire inteligibilă în engleză.");lastText=now;}
                }
            }
        }catch(Exception | LinkageError e){if(running)send("error","Subtitrarea nu poate porni: "+e.getClass().getSimpleName());}
        finally{recorder=null;if(ar!=null){try{ar.stop();}catch(Exception ignored){}ar.release();}main.post(()->{halt();stopSelf();});}
    }
    private void halt(){running=false;AudioRecord ar=recorder;if(ar!=null){try{ar.stop();}catch(Exception ignored){}}}
    @Override public void onDestroy(){halt();if(projection!=null){projection.unregisterCallback(callback);projection.stop();projection=null;}send("stopped","");super.onDestroy();}
}
