package com.jarvis.assistant;
import android.app.*;
import android.content.*;
import android.os.*;
import android.media.AudioManager;
import android.speech.tts.TextToSpeech;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.*;

public class JarvisService extends Service {
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private JarvisHearing hearing;
 private JarvisVoice voice;
 private TextToSpeech fallback;
 private LocalAI ai;
 private boolean active, awake, ready, fallbackReady;
 private volatile boolean closed;
 private String history="";
 private int generation;
 private static final String CHANNEL="jarvis_background";
 @Override public IBinder onBind(Intent i){return null;}
 @Override public void onCreate(){
 super.onCreate();
 hearing=new JarvisHearing(this); voice=new JarvisVoice(this);
 fallback=new TextToSpeech(this,r->{if(r==TextToSpeech.SUCCESS && !closed){fallback.setLanguage(Locale.UK);fallbackReady=true;}});
 fallback.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){
 public void onStart(String id){}
 public void onDone(String id){main.post(()->listen());}
 public void onError(String id){main.post(()->listen());}
 });
 NotificationManager nm=getSystemService(NotificationManager.class);
 nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Jarvis microphone",NotificationManager.IMPORTANCE_LOW));
 nm.createNotificationChannel(new NotificationChannel("jarvis_alerts","Jarvis reminders",NotificationManager.IMPORTANCE_HIGH));
 }
 private Notification notification(String status){
 PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
 PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,JarvisService.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE);
 return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("JARVIS").setContentText(status).setContentIntent(open).setVisibility(Notification.VISIBILITY_SECRET).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"Stop microphone",stop).build();
 }
 private void state(String s){if(active)getSystemService(NotificationManager.class).notify(51,notification(s));}
 @Override public int onStartCommand(Intent i,int flags,int id){
 if(i==null || "STOP".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
 if(active)return START_NOT_STICKY;
 if(android.os.Build.VERSION.SDK_INT >= 30) startForeground(51,notification("Loading AI"),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); else startForeground(51,notification("Loading AI"));
 active=true;
 if(!hearing.available()){state("Speech model missing");stopSelf();return START_NOT_STICKY;}
 worker.execute(()->{
 boolean ok=false;
 try{ai=new LocalAI();ok=ai.loadModel(new File(getFilesDir(),"jarvis.gguf").getAbsolutePath());}catch(Exception|LinkageError e){}
 final boolean loaded=ok;
 main.post(()->{if(!active)return;ready=loaded;if(!ready){state("AI model missing or failed");stopSelf();return;}listen();});
 });
 return START_NOT_STICKY;
 }
 private void listen(){
 if(!active||!ready)return;
 if(getSystemService(KeyguardManager.class).isDeviceLocked()) awake=false;
 state(awake?"Listening for your command":"Waiting for Hey Jarvis");
 hearing.start(t->{if(!active)return;String q=t.trim();if(q.isEmpty()){awake=false;state("No speech recognized; retrying");main.postDelayed(()->listen(),1000);return;}
 if(!awake){
 java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)\\b(?:jar[\\s.\\-]*v[\\s.\\-]*(?:is|es|ice)|j[\\s.\\-]*a[\\s.\\-]*r[\\s.\\-]*v[\\s.\\-]*i[\\s.\\-]*s)\\b").matcher(q);
 if(!m.find()){state("Heard: "+q.substring(0,Math.min(q.length(),100)));main.postDelayed(()->listen(),5000);return;}
 awake=true;q=q.substring(m.end()).replaceFirst("^[\\s,.:!?-]+","").trim();if(q.isEmpty()){speak("At your service, sir.");return;}
 }
 handle(q);
 });
 }
 private void speak(String s){
 if(!active)return;
 state("Speaking");
 voice.speak(s,()->listen(),()->speakFallback(s,0));
 }
 private void speakFallback(String text,int attempt){
 if(!active)return;
 if(!fallbackReady){
  if(attempt<20){main.postDelayed(()->speakFallback(text,attempt+1),250);return;}
  state("Voice engine unavailable");main.postDelayed(()->listen(),1000);return;
 }
 int result=fallback.speak(text,TextToSpeech.QUEUE_FLUSH,null,"jarvis_reply");
 if(result==TextToSpeech.ERROR){state("System speech failed");main.postDelayed(()->listen(),1000);}
 }
 private void handle(String q){
 String n=q.toLowerCase(Locale.ROOT).replaceAll("[.!?]+$","").trim();
 if(n.equals("stop listening")||n.equals("go offline")){stopSelf();return;}
 if(n.equals("standby")||n.equals("goodbye")){awake=false;speak("Standing by, sir.");return;}
 if(n.equals("what time is it")){speak(new java.text.SimpleDateFormat("h:mm a",Locale.UK).format(new java.util.Date()));return;}
 if(n.equals("battery level")||n.equals("what is my battery level")){speak("Battery is "+getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)+" percent.");return;}
 if(n.equals("turn up the volume")||n.equals("turn down the volume")){getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC,n.contains("up")?AudioManager.ADJUST_RAISE:AudioManager.ADJUST_LOWER,0);speak("Volume adjusted.");return;}
 java.util.regex.Matcher timer=java.util.regex.Pattern.compile("(?i)^remind me in (\\d{1,3}) minutes? to (.+)").matcher(q);
 if(timer.matches()){int minutes=Integer.parseInt(timer.group(1));String task=timer.group(2);if(minutes<1||minutes>720){speak("Choose between one and seven hundred twenty minutes.");return;}
 main.postDelayed(()->{if(!active)return;PendingIntent open=PendingIntent.getActivity(this,3,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);getSystemService(NotificationManager.class).notify((int)(System.currentTimeMillis()%100000),new Notification.Builder(this,"jarvis_alerts").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Jarvis reminder").setContentText(task).setContentIntent(open).setAutoCancel(true).build());},minutes*60000L);speak("Reminder set for "+minutes+" minutes while Jarvis is running.");return;}
 if(n.equals("call me") || n.equals("ring me")){
 PendingIntent open=PendingIntent.getActivity(this,4,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
 getSystemService(NotificationManager.class).notify(52,new Notification.Builder(this,"jarvis_alerts").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Jarvis is calling").setContentText("Tap to open Jarvis").setContentIntent(open).setAutoCancel(true).build());
 speak("Call style alert created.");return;
 }
 if(n.matches("^(call|text|message|send|reply|open)\\b.*")){speak("That action requires your approval in the phone interface. Automatic cross app actions are not enabled.");return;}
 if(n.startsWith("remember that ")||n.contains("my saved memories")||n.contains("my favourite")||n.contains("my favorite")){speak("Please manage personal memories in the unlocked app.");return;}
 state("Thinking");final int id=++generation;
 worker.execute(()->{String answer;
 try{if(LiveKnowledge.needsLive(q))answer=LiveKnowledge.search(this,ai,q).answer;else answer=ai.generate("Answer briefly. Previous conversation: "+history+"\\nQuestion: "+q);
 if(answer==null||answer.trim().isEmpty())answer="I could not answer that.";
 history=("User: "+q+" Jarvis: "+answer);if(history.length()>600)history=history.substring(history.length()-600);
 }catch(Exception|LinkageError e){answer="AI processing failed.";}
 final String a=answer;main.post(()->{if(active&&id==generation)speak(a);});
 });
 }
 @Override public void onDestroy(){active=false;closed=true;generation++;main.removeCallbacksAndMessages(null);hearing.shutdown();voice.shutdown();if(fallback!=null)fallback.shutdown();worker.execute(()->{if(ai!=null)ai.releaseModel();});worker.shutdown();super.onDestroy();}
}
