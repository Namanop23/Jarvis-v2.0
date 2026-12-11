package com.jarvis.assistant;
public class JarvisSessionService extends android.service.voice.VoiceInteractionSessionService {
 @Override public android.service.voice.VoiceInteractionSession onNewSession(android.os.Bundle args) {
 return new android.service.voice.VoiceInteractionSession(this) {
 @Override public void onShow(android.os.Bundle args,int flags) {
 super.onShow(args,flags);
 if(getContext().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED){
 try {getContext().startForegroundService(new android.content.Intent(getContext(),JarvisService.class));}
 catch(RuntimeException e){android.util.Log.w("JarvisSession","Unable to start microphone",e);}
 }
 }
 @Override public android.view.View onCreateContentView() {
 android.widget.LinearLayout layout=new android.widget.LinearLayout(getContext());
 layout.setOrientation(1);layout.setPadding(32,32,32,32);
 android.widget.TextView status=new android.widget.TextView(getContext());
 status.setText("JARVIS — say Hey Jarvis when the background notification is ready.");
 layout.addView(status);
 android.widget.Button start=new android.widget.Button(getContext());start.setText("Start listening");
 start.setOnClickListener(v->{try {
 getContext().startForegroundService(new android.content.Intent(getContext(),JarvisService.class));
 status.setText("JARVIS starting. Say Hey Jarvis when ready.");
 }catch(RuntimeException e){status.setText("Cannot start microphone. Check JARVIS microphone permission.");}});
 layout.addView(start);
 android.widget.Button stop=new android.widget.Button(getContext());stop.setText("Stop listening");
 stop.setOnClickListener(v->{getContext().stopService(new android.content.Intent(getContext(),JarvisService.class));hide();});layout.addView(stop);
 return layout;
 }
 };
 }
}
