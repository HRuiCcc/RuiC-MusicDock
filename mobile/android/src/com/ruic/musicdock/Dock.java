package com.ruic.musicdock;

import android.app.Application;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.util.LruCache;
import android.widget.Toast;
import java.io.*;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import static android.media.MediaMetadataRetriever.*;

public final class Dock extends Application {
    static final Track tide=new Track(11,"tide","潮汐来信","MusicDock",60,"tide.jpg",
        "https://raw.githubusercontent.com/HRuiCcc/RuiC-MusicDock/8d96ec794bc572bf80e8efccb98e344bb28c8be0/web/tide.mp3","MP3");
    final Handler ui=new Handler(Looper.getMainLooper());
    final ExecutorService workers=pool(3), saves=pool(2), covers=pool(2);
    final List<Track> library=new ArrayList<>(), results=new ArrayList<>();
    final Map<String,Job> jobs=new LinkedHashMap<>();
    final Map<String,File> files=new ConcurrentHashMap<>();
    final LruCache<String,Bitmap> images=new LruCache<String,Bitmap>(4<<20){
        protected int sizeOf(String key,Bitmap image){return image.getAllocationByteCount();}
    };
    final Set<String> loading=new HashSet<>();
    final LruCache<String,Boolean> missing=new LruCache<>(120);
    SharedPreferences prefs;
    Runnable listener;
    Player player;
    List<Track> queue=Collections.singletonList(tide);
    Track current=tide;
    TreeMap<Integer,String> words=new TreeMap<>();
    int index;
    static ThreadPoolExecutor pool(int n){
        ThreadPoolExecutor e=new ThreadPoolExecutor(n,n,15,TimeUnit.SECONDS,new LinkedBlockingQueue<>());
        e.allowCoreThreadTimeOut(true);return e;
    }
    @Override public void onCreate(){
        super.onCreate();
        prefs=getSharedPreferences("dock",0);
        File[] partial=getFilesDir().listFiles((dir,name)->name.endsWith(".part"));
        workers.execute(()->{
            if(partial!=null)for(File f:partial)f.delete();
            File[] entries=getFilesDir().listFiles((dir,name)->name.endsWith(".json"));
            List<Track> tracks=new ArrayList<>();
            if(entries!=null){
                Arrays.sort(entries,Comparator.comparingLong(File::lastModified).reversed());
                for(File f:entries)try{
                    Track t=Track.decode(text(f));
                    File music=part(t,"."+t.quality.toLowerCase(Locale.US));
                    if(music.isFile()){tracks.add(t);files.put(t.key(),music);}
                }catch(Exception ignored){}
            }
            TreeMap<Integer,String> demo=lyrics(tide);
            ui.post(()->{library.addAll(tracks);if(current==tide)words=demo;changed();});
        });
    }
    void changed(){if(listener!=null)listener.run();}
    void say(String s){ui.post(()->Toast.makeText(this,s,Toast.LENGTH_SHORT).show());}
    File part(Track t,String ext){return new File(getFilesDir(),t.key()+ext);}
    static String text(File f)throws Exception{return new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);}
    static String small(InputStream stream)throws Exception{
        try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[4096]; int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>1024*1024)throw new IOException();out.write(buf,0,n);}
            return out.toString("UTF-8");
        }
    }
    boolean high(){return prefs.getBoolean("lossless",true);}
    TreeMap<Integer,String> lyrics(Track t){
        try{
            if(t.source==11)return Track.lines(small(getAssets().open("tide.lrc")));
            File f=part(t,".lrc");
            if(f.exists())return Track.lines(text(f));
            if(!files.containsKey(t.key())&&t.source!=10)return Track.lines(Sources.lyrics(t));
        }catch(Exception ignored){}
        return new TreeMap<>();
    }
    static Bitmap decode(byte[] data){
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(data,0,data.length,o);
        o.inJustDecodeBounds=false;o.inSampleSize=1;
        while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>512)o.inSampleSize*=2;
        return BitmapFactory.decodeByteArray(data,0,data.length,o);
    }
    Bitmap image(Track t){
        String key=t.key();
        Bitmap b=images.get(key);
        if(b!=null||missing.get(key)!=null||t.cover.isEmpty()||!loading.add(key))return b;
        covers.execute(()->{
            Bitmap cover=null;
            try {
                File f=part(t,".jpg");
                if(t.source==11){try(InputStream in=getAssets().open("tide.jpg")){cover=BitmapFactory.decodeStream(in);}}
                else if(f.exists())cover=BitmapFactory.decodeFile(f.getPath());
                else if(!files.containsKey(key))cover=decode(Sources.read(t.cover,null,2<<20));
            }catch(Exception ignored){}
            if(cover!=null)images.put(key,cover);else missing.put(key,true);
            ui.post(()->{loading.remove(key);changed();});
        });
        return null;
    }
    void play(List<Track> list,int position){
        if(list.isEmpty())return;
        queue=new ArrayList<>(list);index=position;
        startForegroundService(new Intent(this,Player.class).setAction("select"));
    }
    void toggle(){if(player==null)play(queue,index);else player.toggle();}
    int mode(){return prefs.getInt("mode",0);}
    int next(int delta){
        if(mode()==2&&queue.size()>1)delta=ThreadLocalRandom.current().nextInt(1,queue.size());
        return Math.floorMod(index+delta,queue.size());
    }
    void step(int delta){play(queue,next(delta));}
    void delete(Track t){
        String key=t.key();
        File f=files.get(key);
        if(f!=null&&!f.delete()&&f.exists()){say("删除失败");return;}
        files.remove(key);jobs.remove(key);library.removeIf(x->x.key().equals(key));
        for(String ext:new String[]{".json",".lrc",".jpg"})part(t,ext).delete();
        if(current.key().equals(key)){
            if(player!=null)player.close();
            queue=Collections.singletonList(tide);index=0;current=tide;words=lyrics(tide);
        }else{
            List<Track> copy=new ArrayList<>(queue);
            copy.removeIf(x->x.key().equals(key));queue=copy;index=Math.max(0,queue.indexOf(current));
        }
        changed();
    }
    void enqueue(Track t){
        if(files.containsKey(t.key())||t.source==10)return;
        Job old=jobs.get(t.key());if(old!=null&&!old.done)return;
        Job j=new Job(t);jobs.put(t.key(),j);saves.execute(j);
    }
    String name(Uri uri){
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst())return c.getString(0);
        }catch(Exception ignored){}
        return "本地音乐";
    }
    void importFiles(List<Uri> items){
        workers.execute(()->{
            Map<String,Uri> lrc=new HashMap<>();List<Track> tracks=new ArrayList<>();
            for(Uri uri:items){
                String name=name(uri),stem=name.replaceFirst("\\.[^.]*$","");
                if(name.toLowerCase(Locale.US).endsWith(".lrc"))lrc.put(stem,uri);
                else tracks.add(new Track(10,uri.toString(),stem,"本地音乐",0,"",uri.toString(),""));
            }
            ui.post(()->{
                for(Track t:tracks){
                    if(files.containsKey(t.key())||(jobs.containsKey(t.key())&&!jobs.get(t.key()).done))continue;
                    Job job=new Job(t); job.sidecar=lrc.get(t.title);jobs.put(t.key(),job);saves.execute(job);
                }
                if(tracks.isEmpty())say("请选择音频，可同时选同名 LRC");changed();
            });
        });
    }
    final class Job implements Runnable {
        final Track t; final boolean lossless=high();
        volatile String status="排队中";
        volatile boolean cancel,done;
        volatile HttpURLConnection active;
        void cancelDownload(){
            cancel=true;
            HttpURLConnection current=active;
            if(current!=null)workers.execute(current::disconnect);
        }
        Uri sidecar;
        Job(Track t){this.t=t;}
        void check()throws IOException{if(cancel)throw new InterruptedIOException();}
        void progress(String s){status=s;ui.post(Dock.this::changed);}
        @Override public void run(){
            File tmp=part(t,".part");
            HttpURLConnection conn=null;
            try{
                check();progress("准备中");
                InputStream stream;long total=0;
                if(t.source==10)stream=getContentResolver().openInputStream(Uri.parse(t.link));
                else{
                    conn=Sources.open(Sources.resolve(t,lossless));active=conn;check();
                    conn.setReadTimeout(75000);conn.setConnectTimeout(16000);progress("连接音频服务器");
                    if(conn.getResponseCode()!=200)throw new java.net.ProtocolException("HTTP "+conn.getResponseCode());
                    total=conn.getContentLengthLong();stream=conn.getInputStream();
                }
                try(InputStream in=stream;OutputStream out=new FileOutputStream(tmp)){
                    int n;long bytes=0,last=0;byte[] buf=new byte[32768];
                    while((n=in.read(buf))!=-1){
                        check();out.write(buf,0,n);bytes+=n;
                        if(SystemClock.elapsedRealtime()-last>400){
                            progress(total>0?(bytes*100/total)+"%":(bytes/1024)+" KB");
                            last=SystemClock.elapsedRealtime();
                        }
                    }
                    if(bytes<512||total>0&&bytes!=total)throw new IOException();
                }
                check();progress("校验音频");
                MediaMetadataRetriever meta=new MediaMetadataRetriever();
                String ext,artist=t.artist,title=t.title;int duration;Bitmap art=images.get(t.key());
                try{
                    meta.setDataSource(tmp.getPath());
                    duration=Integer.parseInt(meta.extractMetadata(METADATA_KEY_DURATION))/1000;
                    if(meta.extractMetadata(METADATA_KEY_HAS_AUDIO)==null||meta.extractMetadata(METADATA_KEY_HAS_VIDEO)!=null||duration<1)throw new IOException();
                    String mime=meta.extractMetadata(METADATA_KEY_MIMETYPE);
                    if(mime==null)throw new IOException();
                    ext=mime.contains("flac")?"flac":mime.contains("ogg")?"ogg":mime.contains("wav")?"wav":mime.contains("mp4")?"m4a":mime.contains("aac")?"aac":mime.contains("opus")?"opus":"mp3";
                    if(t.source==10){
                        String a=meta.extractMetadata(METADATA_KEY_ARTIST),s=meta.extractMetadata(METADATA_KEY_TITLE);
                        if(a!=null)artist=a;if(s!=null)title=s;
                        byte[] data=meta.getEmbeddedPicture();if(data!=null)art=decode(data);
                    }
                }finally{meta.release();}
                if(t.duration>=30&&duration<t.duration*.8)throw new EOFException();
                String lrc="";
                try{lrc=sidecar!=null?small(getContentResolver().openInputStream(sidecar)):t.source==11?small(getAssets().open("tide.lrc")):Sources.lyrics(t);}catch(Exception ignored){}
                check();
                if(art==null&&!t.cover.isEmpty()&&t.source!=11)try{art=decode(Sources.read(t.cover,null,2<<20));}catch(Exception ignored){}
                if(art!=null&&t.source!=11)try(OutputStream out=new FileOutputStream(part(t,".jpg"))){art.compress(Bitmap.CompressFormat.JPEG,85,out);}
                if(!lrc.isEmpty())Files.write(part(t,".lrc").toPath(),lrc.getBytes(StandardCharsets.UTF_8));
                Track saved=new Track(t.source,t.id,title,artist,duration,art!=null?"saved":t.cover,"",ext.toUpperCase(Locale.US));
                File dest=part(t,"."+ext);check();
                Files.write(part(t,".json").toPath(),saved.encode().getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(),dest.toPath());
                files.put(t.key(),dest);
                ui.post(()->{missing.remove(t.key());library.add(0,saved);done=true;status="已存入曲库";changed();});
            }catch(Exception e){
                String error=cancel?"已取消":e instanceof EOFException?"仅试听片段，已丢弃":
                    e instanceof java.net.SocketTimeoutException?"连接超时，点右侧重试":
                    e instanceof java.net.ProtocolException?"音源返回 "+e.getMessage():
                    t.source==10?"导入失败，请检查格式":"下载失败，请换音源或重试";
                if(!cancel)android.util.Log.i("MusicDock","save "+t.source+" "+e.getClass().getSimpleName());
                for(String ext:new String[]{".json",".jpg",".lrc"})part(t,ext).delete();
                ui.post(()->{done=true;status=error;changed();});
            }finally{active=null;if(conn!=null)conn.disconnect();tmp.delete();}
        }
    }
}
