package org.vietnom.app;

import androidx.activity.ComponentActivity;
import android.content.res.AssetManager;
import android.media.*;
import android.os.Bundle;
import android.widget.Toast;
import android.speech.tts.TextToSpeech;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;
import android.speech.tts.UtteranceProgressListener;

public class MainActivity extends ComponentActivity {
  private static final String DIR="vits-piper-vi_VN-vais1000-medium";
  private final SpeechState speech = new SpeechState();
  private volatile OfflineTts tts;
  private volatile boolean loading;
  private volatile AudioTrack track;
  private volatile boolean cancelled;
  private final ConcurrentHashMap<String,JSONObject> ranges=new ConcurrentHashMap<>();
  private void mark(JSONObject item){
    runOnUiThread(()->{if(!cancelled) speech.mark(item.optInt("start"),item.optInt("end"));});
  }
  private TextToSpeech systemTts;
  private volatile boolean systemTtsReady;
  private final ConcurrentHashMap<String,CountDownLatch> speechWaiters=new ConcurrentHashMap<>();
  private final ExecutorService speechExecutor=Executors.newSingleThreadExecutor();
  private final AtomicBoolean speaking=new AtomicBoolean(false);

  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    HomeKt.showHome(this, speech, new SpeechBridge());
    systemTts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS){int result=systemTts.setLanguage(Locale.ENGLISH);if(result==TextToSpeech.LANG_MISSING_DATA||result==TextToSpeech.LANG_NOT_SUPPORTED)systemTts.setLanguage(Locale.getDefault());systemTts.setSpeechRate(.9f);systemTts.setOnUtteranceProgressListener(new UtteranceProgressListener(){public void onStart(String id){JSONObject item=ranges.get(id);if(item!=null) mark(item.optJSONArray("words").optJSONObject(0));}
      @Override public void onRangeStart(String id,int start,int end,int frame){
        JSONObject item=ranges.get(id);
        if(item==null)return;
        int offset=item.optInt("start")+start;
        JSONArray words=item.optJSONArray("words");
        for(int i=0;i<words.length();i++){
          JSONObject word=words.optJSONObject(i);
          if(word.optInt("end")>offset){mark(word);break;}
        }
      }public void onDone(String id){CountDownLatch l=speechWaiters.remove(id);if(l!=null)l.countDown();}public void onError(String id){onDone(id);}});systemTtsReady=true;}});
  }

  private void toast(String text){runOnUiThread(()->Toast.makeText(this,text,Toast.LENGTH_LONG).show());}

  private void copyAssets(String assetPath, File target) throws IOException {
    AssetManager am=getAssets(); String[] children=am.list(assetPath);
    if(children!=null && children.length>0){
      if(!target.exists()&&!target.mkdirs())throw new IOException("mkdir failed");
      for(String child:children)copyAssets(assetPath+"/"+child,new File(target,child));
    }else{
      if(target.exists()&&target.length()>0)return;
      File parent=target.getParentFile(); if(parent!=null&&!parent.exists())parent.mkdirs();
      try(InputStream in=am.open(assetPath,AssetManager.ACCESS_STREAMING);OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){byte[] buffer=new byte[1024*256];int n;while((n=in.read(buffer))>0)out.write(buffer,0,n);}
    }
  }

  private synchronized boolean ensureTts(){
    if(tts!=null)return true; if(loading)return false; loading=true;
    try{
      File root=new File(getFilesDir(),DIR); copyAssets(DIR,root);
      OfflineTtsVitsModelConfig v=new OfflineTtsVitsModelConfig();
      v.setModel(new File(root,"vi_VN-vais1000-medium.onnx").getAbsolutePath());
      v.setTokens(new File(root,"tokens.txt").getAbsolutePath());
      v.setDataDir(new File(root,"espeak-ng-data").getAbsolutePath());
      v.setNoiseScale(.667f);v.setNoiseScaleW(.8f);v.setLengthScale(1.08f);
      OfflineTtsModelConfig m=new OfflineTtsModelConfig();m.setVits(v);m.setNumThreads(2);m.setProvider("cpu");
      OfflineTtsConfig c=new OfflineTtsConfig();c.setModel(m);c.setMaxNumSentences(1);c.setSilenceScale(.25f);
      tts=new OfflineTts(null,c); return true;
    }catch(Throwable e){toast("离线语音初始化失败："+e.getClass().getSimpleName());return false;}finally{loading=false;}
  }

  private synchronized void play(GeneratedAudio a,JSONObject item){
    if(cancelled)return;
    if(track!=null){try{track.stop();track.release();}catch(Exception ignored){}}
    float[] x=a.getSamples(); short[] pcm=new short[x.length];
    for(int i=0;i<x.length;i++){float sample=Math.max(-1f,Math.min(1f,x[i]));pcm[i]=(short)(sample*32767f);}
    int bytes=Math.max(2,pcm.length*2);
    track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(a.getSampleRate()).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(bytes).setTransferMode(AudioTrack.MODE_STATIC).build();
    int written=track.write(pcm,0,pcm.length,AudioTrack.WRITE_BLOCKING);if(written<=0)throw new IllegalStateException("AudioTrack write failed: "+written);
    // OfflineTts provides PCM without word timestamps. Follow the playback head
    // without pausing or splitting the waveform to change the highlighted word.
    JSONArray words=item.optJSONArray("words");
    int total=item.optInt("weight");
    int current=-1;
    try {
      if(cancelled)return;
      track.play();
      while(!cancelled && track.getPlayState()==AudioTrack.PLAYSTATE_PLAYING){
        int frame=track.getPlaybackHeadPosition();
        int next=current;
        while(next+1<words.length() &&
              (long)words.optJSONObject(next+1).optInt("at")*written <= (long)frame*total) next++;
        if(next!=current){current=next;mark(words.optJSONObject(current));}
        if(frame>=written-1)break;
        try{Thread.sleep(24);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}
      }
    } finally {
      try{track.stop();}catch(IllegalStateException ignored){}
      track.release();
      track=null;
    }
  }

  private void setSpeechUi(boolean busy,String label){
    runOnUiThread(() -> speech.setLabel(busy ? label : ""));
  }

  private String localizeForeignPronunciation(String text){
    return text
      .replaceAll("(?i)\\bCOVID(?:-?19)?\\b","cô vít mười chín")
      .replaceAll("(?i)\\bUSD\\b","đô la Mỹ")
      .replaceAll("(?i)\\bEU\\b","ê u")
      .replaceAll("(?i)\\bUSA\\b","Hoa Kỳ")
      .replaceAll("(?i)\\bUK\\b","Anh Quốc")
      .replaceAll("(?i)\\bUN\\b","Liên Hiệp Quốc")
      .replaceAll("(?i)\\bWHO\\b","Tổ chức Y tế Thế giới")
      .replaceAll("(?i)\\bAI\\b","ây ai")
      .replaceAll("(?i)\\bTV\\b","ti vi")
      .replaceAll("(?i)\\bGDP\\b","gi đi pi")
      .replaceAll("(?i)\\bUSB\\b","u ét bê");
  }

  public class SpeechBridge {
    public void stop(){
      cancelled=true;
      if(systemTts!=null)systemTts.stop();
      for(CountDownLatch waiter:speechWaiters.values()) waiter.countDown();
      speech.mark(-1,-1);
    }

    public void speakSegments(String json,float speed){
      if(!speaking.compareAndSet(false,true))return;
      cancelled=false;
      setSpeechUi(true,"准备中…");
      speechExecutor.execute(()->{
        try{
          JSONArray segments=new JSONArray(json);
          for(int i=0;i<segments.length()&&!cancelled;i++){
            JSONObject item=segments.getJSONObject(i);
            String text=item.getString("text");
            if("foreign".equals(item.getString("type"))&&systemTtsReady){
              String id="foreign-"+System.nanoTime();
              CountDownLatch latch=new CountDownLatch(1);
              speechWaiters.put(id,latch);
              ranges.put(id,item);
              runOnUiThread(()->{
                if(cancelled){latch.countDown();return;}
                systemTts.setSpeechRate(speed * (.9f / .93f));
                if(systemTts.speak(text,TextToSpeech.QUEUE_FLUSH,null,id)==TextToSpeech.ERROR)latch.countDown();
              });
              latch.await(30,TimeUnit.SECONDS);
              speechWaiters.remove(id);
              ranges.remove(id);
            }else{
              if(!ensureTts()||cancelled)return;
              play(tts.generate(text,0,speed),item);
            }
            runOnUiThread(()->speech.mark(-1,-1));
          }
        }catch(Exception e){if(!cancelled)toast("朗读失败："+e.getClass().getSimpleName());}
        finally{runOnUiThread(()->{speech.mark(-1,-1);speech.setLabel("");speaking.set(false);});}
      });
    }
  }

  @Override protected void onDestroy(){
    new SpeechBridge().stop();
    speechExecutor.execute(()->{if(tts!=null)tts.release();});
    speechExecutor.shutdown();
    if(systemTts!=null)systemTts.shutdown();
    super.onDestroy();
  }
}
