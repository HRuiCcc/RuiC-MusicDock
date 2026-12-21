package com.ruic.musicdock;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import java.io.File;
import java.util.TreeMap;
import java.util.concurrent.Future;
import static android.media.session.PlaybackState.*;

public final class Player extends Service {
    private Dock app;
    private MediaPlayer audio;
    private MediaSession session;
    private AudioFocusRequest focus;
    private AudioManager manager;
    private final AudioAttributes music=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private Future<?> request,lyricRequest;
    private int token;
    boolean ready,playing;
    private final BroadcastReceiver unplugged=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent i){pause();}
    };
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        app=(Dock)getApplication();app.player=this;
        manager=getSystemService(AudioManager.class);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(music)
            .setOnAudioFocusChangeListener(v->{if(v<0)pause();}).build();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("player","音乐播放",NotificationManager.IMPORTANCE_LOW));
        session=new MediaSession(this,"MusicDock");
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){resumeAudio();}
            @Override public void onPause(){pause();}
            @Override public void onSkipToNext(){app.step(1);}
            @Override public void onSkipToPrevious(){app.step(-1);}
            @Override public void onSeekTo(long ms){seek((int)ms);}
            @Override public void onStop(){close();}
        });
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(unplugged,filter,RECEIVER_NOT_EXPORTED);else registerReceiver(unplugged,filter);
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        app.player=this;
        if(i==null){close();return START_NOT_STICKY;}
        switch(i.getAction()){
            case "toggle":toggle();break;
            case "next":app.step(1);break;
            case "prev":app.step(-1);break;
            default:load(app.queue.get(app.index));
        }
        return START_NOT_STICKY;
    }
    private void reset(){
        token++;ready=false;playing=false;
        if(request!=null)request.cancel(true);
        if(lyricRequest!=null)lyricRequest.cancel(true);
        if(audio!=null){audio.release();audio=null;}
        manager.abandonAudioFocusRequest(focus);
    }
    private void load(Track t){
        reset();int ticket=token;
        app.current=t;app.words.clear();session.setActive(true);publish();
        File local=app.files.get(t.key());
        boolean high=app.high();
        request=app.workers.submit(()->{
            try{
                String path=local==null?Sources.resolve(t,high):local.getPath();
                app.ui.post(()->{if(ticket==token)prepare(path);});
            }catch(Exception e){app.ui.post(()->{if(ticket==token)failed();});}
        });
        lyricRequest=app.workers.submit(()->{
            TreeMap<Integer,String> words=app.lyrics(t);
            app.ui.post(()->{if(ticket==token){app.words=words;app.changed();}});
        });
    }
    private void prepare(String path){
        try{
            audio=new MediaPlayer();audio.setAudioAttributes(music);audio.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            audio.setOnErrorListener((mp,what,extra)->{if(mp==audio)failed();return true;});
            audio.setOnPreparedListener(mp->{if(mp==audio){ready=true;resumeAudio();}});
            audio.setOnCompletionListener(mp->{
                if(mp!=audio)return;
                if(app.mode()==1||app.queue.size()==1){mp.seekTo(0);mp.start();state(0);}
                else{app.index=app.next(1);load(app.queue.get(app.index));}
            });
            if(path.startsWith("https://ccmixter.org/")){
                audio.setDataSource(this,android.net.Uri.parse(path),java.util.Collections.singletonMap("Referer","https://ccmixter.org/"));
            }else audio.setDataSource(path);
            audio.prepareAsync();
        }catch(Exception e){failed();}
    }
    void toggle(){if(!ready)close();else if(playing)pause();else resumeAudio();}
    private void resumeAudio(){
        if(!ready||playing)return;
        if(manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){app.say("其他应用正在使用音频");close();return;}
        audio.start();playing=true;publish();
    }
    private void pause(){
        if(!playing)return;
        audio.pause();playing=false;manager.abandonAudioFocusRequest(focus);publish();
    }
    void seek(int ms){if(ready){audio.seekTo(Math.max(0,ms));state(ms);}}
    int position(){return ready?Math.max(0,audio.getCurrentPosition()):0;}
    int duration(){return ready?Math.max(0,audio.getDuration()):app.current.duration*1000;}
    private void failed(){app.say("暂时无法播放，请检查网络或更换音源");close();}
    void close(){
        reset();session.setActive(false);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
        app.player=null;app.changed();
    }
    private PendingIntent action(String action){
        return PendingIntent.getService(this,0,new Intent(this,Player.class).setAction(action),PendingIntent.FLAG_IMMUTABLE);
    }
    private void state(int ms){
        session.setPlaybackState(new PlaybackState.Builder().setActions(ACTION_PLAY|ACTION_PAUSE|ACTION_PLAY_PAUSE|ACTION_SEEK_TO|ACTION_SKIP_TO_NEXT|ACTION_SKIP_TO_PREVIOUS|ACTION_STOP)
            .setState(!ready?STATE_BUFFERING:playing?STATE_PLAYING:STATE_PAUSED,ms,playing?1:0).build());
    }
    private void publish(){
        Track t=app.current;state(position());
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,t.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,t.artist).putLong(MediaMetadata.METADATA_KEY_DURATION,duration()).build());
        Notification n=new Notification.Builder(this,"player").setContentTitle(t.title).setContentText(t.artist)
            .setSmallIcon(R.drawable.note).setOnlyAlertOnce(true).setShowWhen(false)
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,Main.class),PendingIntent.FLAG_IMMUTABLE))
            .addAction(android.R.drawable.ic_media_previous,"上一首",action("prev"))
            .addAction(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"暂停":"播放",action("toggle"))
            .addAction(android.R.drawable.ic_media_next,"下一首",action("next"))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();
        if(!ready||playing)startForeground(1,n);
        else{getSystemService(NotificationManager.class).notify(1,n);stopForeground(STOP_FOREGROUND_DETACH);}
        app.changed();
    }
    @Override public void onDestroy(){
        reset();unregisterReceiver(unplugged);session.release();
        if(app.player==this){app.player=null;app.changed();}
        getSystemService(NotificationManager.class).cancel(1);super.onDestroy();
    }
}
