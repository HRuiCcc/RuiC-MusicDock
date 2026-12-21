package com.ruic.musicdock;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class Sources {
    static final String[] names={"网易云","酷我","5sing","Audius","ccMixter","维基共享","Jamendo","FMA","互联网档案馆","QQ 音乐","本地","示例"};
    static final String NET="https://music.163.com/api/", FIVE="http://mobileapi.5sing.kugou.com/song/",
        JAM="https://www.jamendo.com/api/", ARCH="https://archive.org/";
    static String enc(String s) throws Exception {return URLEncoder.encode(s,"UTF-8").replace("+","%20");}
    static String secure(String url) throws IOException {
        String value=url.replaceFirst("^http://","https://");
        if(!value.startsWith("https://")||new URL(value).getHost().isEmpty())throw new IOException("暂无公开音频");
        return value;
    }
    static HttpURLConnection open(String url) throws Exception {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        if(!url.startsWith(FIVE)&&!url.startsWith("http://search.5sing.kugou.com/"))url=secure(url);
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(8000); c.setReadTimeout(url.startsWith("https://ccmixter.org/")?24000:12000);
        c.setRequestProperty("User-Agent","MusicDock/2.1 (https://github.com/HRuiCcc/RuiC-MusicDock)");
        String host=c.getURL().getHost();
        if(host.equals("music.163.com")) c.setRequestProperty("Referer","https://music.163.com/");
        if(host.endsWith(".qq.com")) c.setRequestProperty("Referer","https://y.qq.com/");
        if(host.equals("mobi.kuwo.cn")) c.setRequestProperty("User-Agent","okhttp/3.10.0");
        if(host.equals("search.kuwo.cn")) c.setRequestProperty("Referer","https://www.kuwo.cn/");
        if(host.endsWith(".5sing.kugou.com"))c.setRequestProperty("Referer","http://5sing.kugou.com/");
        if(host.equals("ccmixter.org")) c.setRequestProperty("Referer","https://ccmixter.org/");
        if(host.equals("freemusicarchive.org")) c.setRequestProperty("Referer","https://freemusicarchive.org/");
        if(url.startsWith(JAM)) {
            String n=Double.toString(Math.random());
            byte[] hash=MessageDigest.getInstance("SHA-1").digest((c.getURL().getPath()+n).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex=new StringBuilder();
            for(byte b:hash)hex.append(String.format("%02x",b&255));
            c.setRequestProperty("Accept","application/json, text/plain, */*");
            c.setRequestProperty("x-jam-call","$"+hex+"*"+n+"~");
            c.setRequestProperty("x-jam-version","4rkl5f"); c.setRequestProperty("x-requested-with","XMLHttpRequest");
            c.setRequestProperty("Referer","https://www.jamendo.com/search");
        }
        return c;
    }
    static byte[] read(String url,String form,int max) throws Exception {
        HttpURLConnection c=open(url);
        try {
            if(form!=null){
                c.setDoOutput(true); c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
                try(OutputStream out=c.getOutputStream()){out.write(form.getBytes(StandardCharsets.UTF_8));}
            }
            if(c.getResponseCode()!=200) throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream(); ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] b=new byte[16384]; int n;
                while((n=in.read(b))!=-1){
                    if(bytes.size()+n>max || Thread.currentThread().isInterrupted()) throw new IOException();
                    bytes.write(b,0,n);
                }
                return bytes.toByteArray();
            }
        } finally {c.disconnect();}
    }
    static String raw(String url) throws Exception {return new String(read(url,null,4<<20),StandardCharsets.UTF_8);}
    static JSONObject get(String url) throws Exception {return new JSONObject(raw(url));}
    static JSONObject post(String url,String form) throws Exception {return new JSONObject(new String(read(url,form,4<<20),StandardCharsets.UTF_8));}
    static JSONObject obj(JSONObject o,String key){JSONObject v=o.optJSONObject(key);return v==null?new JSONObject():v;}
    static JSONArray arr(JSONObject o,String key){JSONArray a=o.optJSONArray(key);return a==null?new JSONArray():a;}
    static JSONObject first(JSONArray a){return a.optJSONObject(0)==null?new JSONObject():a.optJSONObject(0);}
    static String val(JSONObject o,String...keys){
        for(String k:keys)if(!o.isNull(k)&&!o.optString(k).isEmpty())return o.optString(k);
        return "";
    }
    static String artists(JSONArray items){
        StringJoiner out=new StringJoiner(" / ");
        for(int i=0;i<items.length();i++)if(items.optJSONObject(i)!=null)out.add(items.optJSONObject(i).optString("name"));
        return out.toString();
    }
    static int seconds(String s){
        try{double total=0;for(String t:s.split(":"))total=total*60+Double.parseDouble(t);return (int)total;}
        catch(Exception e){return 0;}
    }
    static List<JSONObject> fma(String html) {
        List<JSONObject> list=new ArrayList<>();
        Matcher m=Pattern.compile("data-track-info='([^']+)'").matcher(html);
        while(m.find())try{list.add(new JSONObject(m.group(1).replace("&quot;","\"").replace("&#039;","'").replace("&amp;","&")));}catch(Exception ignored){}
        return list;
    }
    static List<Track> search(int src,String word,boolean lossless) throws Exception {
        String q=enc(word);
        switch(src){
            case 0:return parse(0,arr(obj(post(NET+"cloudsearch/pc","s="+q+"&type=1&limit=20&offset=0"),"result"),"songs"),lossless);
            case 1:return parse(1,arr(get("https://search.kuwo.cn/r.s?all="+q+"&ft=music&itemset=web_2013&client=kt&pn=0&rn=20&rformat=json&encoding=utf8"),"abslist"),lossless);
            case 2:return parse(2,arr(get("http://search.5sing.kugou.com/home/json?keyword="+q+"&sort=1&page=1&filter=0&type=0"),"list"),lossless);
            case 3:return parse(3,arr(get("https://api.audius.co/v1/tracks/search?query="+q+"&limit=20&app_name=MusicDock"),"data"),lossless);
            case 4:return parse(4,new JSONArray(raw("https://ccmixter.org/api/query?f=json&search="+q+"&limit=5")),lossless);
            case 5:{
                JSONObject r=get("https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrsearch=filetype%3Aaudio%20"+q+"&gsrnamespace=6&gsrlimit=20&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&iiextmetadatafilter=Artist");
                if(r.has("error"))throw new IOException();
                JSONObject pages=obj(obj(r,"query"),"pages");
                JSONArray items=new JSONArray();
                for(Iterator<String> it=pages.keys();it.hasNext();)items.put(pages.getJSONObject(it.next()));
                return parse(5,items,lossless);
            }
            case 6:return parse(6,new JSONArray(raw(JAM+"search?query="+q+"&type=track&limit=20&identities=www&offset=0")),lossless);
            case 7:return parse(7,new JSONArray(fma(raw("https://freemusicarchive.org/search?quicksearch="+q+"&pageSize=20&page=1"))),lossless);
            default:return archive(word,lossless);
        }
    }
    static List<Track> parse(int src,JSONArray rows,boolean lossless) {
        List<Track> out=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(int i=0;i<rows.length()&&out.size()<300;i++){
            JSONObject r=rows.optJSONObject(i);if(r==null)continue;
            String id=val(r,"id"), name=val(r,"name","title"), artist="", cover="", link="",quality="";
            int time=seconds(val(r,"duration"));
            switch(src){
                case 0:
                    artist=artists(arr(r,r.has("ar")?"ar":"artists"));
                    time=r.optInt("dt",r.optInt("duration"))/1000;
                    cover=val(obj(r,r.has("al")?"al":"album"),"picUrl");
                    if(!cover.isEmpty()&&!cover.contains("?"))cover+="?param=240y240";
                    break;
                case 1:
                    id=val(r,"DC_TARGETID","MUSICRID","rid","musicrid").replace("MUSIC_","");
                    name=val(r,"SONGNAME","NAME","name"); artist=val(r,"ARTIST","artist"); time=r.optInt("DURATION",time);
                    cover=val(r,"web_albumpic_short","PICPATH","pic","albumpic");
                    if(!cover.isEmpty()&&!cover.startsWith("http"))cover="https://img1.kuwo.cn/star/albumcover/"+cover;
                    break;
                case 2:
                    id=val(r,"songId"); if(id.isEmpty())continue;
                    id+=":"+r.optString("typeEname","yc"); name=val(r,"songName");artist=val(r,"singer");break;
                case 3:
                    if(!r.optBoolean("is_streamable",true)) continue;
                    artist=val(obj(r,"user"),"name");cover=val(obj(r,"artwork"),"150x150","480x480");
                    link="https://api.audius.co/v1/tracks/"+id+"/stream?app_name=MusicDock";break;
                case 4:
                    id=val(r,"upload_id"); name=val(r,"upload_name");artist=val(r,"user_name");
                    JSONArray files=arr(r,"files");
                    for(int j=0;j<files.length();j++){
                        JSONObject file=files.optJSONObject(j);if(file==null) continue;
                        JSONObject info=obj(file,"file_format_info");
                        String ext=val(info,"default-ext");
                        if(ext.isEmpty())ext=val(file,"file_name").replaceFirst("^.*\\.","").toLowerCase(Locale.US);
                        if(!ext.matches("mp3|flac|wav|m4a|ogg")||!val(file,"download_url").startsWith("http"))continue;
                        link=val(file,"download_url");quality=ext.toUpperCase(Locale.US);time=seconds(val(info,"ps"));
                        if(ext.equals(lossless?"flac":"mp3"))break;
                    }
                    if(link.isEmpty())continue;break;
                case 5:
                    JSONObject info=first(arr(r,"imageinfo"));link=val(info,"url");
                    if(!val(info,"mime").matches("audio/.*|application/ogg")||link.isEmpty())continue;
                    id=val(r,"pageid");artist=val(obj(obj(info,"extmetadata"),"Artist"),"value");
                    name=name.replaceFirst("^File:","").replaceFirst("\\.[^.]+$","").replace('_',' ');
                    quality=link.substring(link.lastIndexOf('.')+1).toUpperCase(Locale.US);break;
                case 6:
                    artist=val(obj(r,"artist"),"name");cover=val(obj(obj(r,"cover"),"small"),"size150","size200");break;
                case 7:
                    link=val(r,"url");artist=val(r,"artistName");
                    if(!link.startsWith("https://freemusicarchive.org/"))continue;
                    break;
                case 9:
                    id=val(r,"songmid");name=val(r,"songname","name");artist=artists(arr(r,"singer"));time=r.optInt("interval");
                    if(!val(r,"albummid").isEmpty())cover="https://y.gtimg.cn/music/photo_new/T002R300x300M000"+val(r,"albummid")+".jpg";
            }
            if(!id.isEmpty()&&seen.add(id)) out.add(new Track(src,id,name,artist,time,cover,link,quality));
        }
        return out;
    }

    static List<Track> archive(String word,boolean lossless)throws Exception{
        JSONArray docs=arr(obj(get(ARCH+"advancedsearch.php?q="+enc("title:("+word.replaceAll("[^\\p{L}\\p{N} ]"," ")+") AND mediatype:audio AND collection:(netlabels OR audio_music OR etree OR opensource_audio)")+"&fl%5B%5D=identifier&rows=3&output=json&sort%5B%5D=downloads%20desc"),"response"),"docs");
        List<Track> out=new ArrayList<>();
        for(int i=0;i<docs.length();i++){
            String id=enc(docs.getJSONObject(i).getString("identifier"));
            JSONObject meta=get(ARCH+"metadata/"+id);
            JSONArray files=arr(meta,"files");
            Map<String,Track> best=new LinkedHashMap<>();
            for(int j=0;j<files.length();j++){
                JSONObject f=files.getJSONObject(j);String name=val(f,"name");
                if(!name.matches("(?i).+\\.(flac|mp3|wav)")||name.matches("(?i).*(sample|preview)\\..*"))continue;
                String stem=name.substring(0,name.lastIndexOf('.')),ext=name.substring(stem.length()+1).toUpperCase(Locale.US);
                if(best.containsKey(stem)&&!ext.equals(lossless?"FLAC":"MP3"))continue;
                best.put(stem,new Track(8,id+"/"+name,f.optString("title",stem),val(obj(meta,"metadata"),"creator"),seconds(val(f,"length")),ARCH+"services/img/"+id,ARCH+"download/"+id+"/"+enc(name).replace("%2F","/"),ext));
            }
            for(Track t:best.values()){out.add(t);if(out.size()==20)return out;}
        }
        return out;
    }
    static List<Track> playlist(String url)throws Exception{
        URL parsed=new URL(url); String host=parsed.getHost().toLowerCase(Locale.ROOT);
        if(parsed.getUserInfo()!=null||parsed.getPort()!=-1||!parsed.getProtocol().matches("https?")||(!url.contains("/playlist")&&!url.contains("disstid=")&&!url.contains("pid=")))throw new IOException();
        Matcher m=Pattern.compile("(?:[?&](?:id|pid|disstid)=|/playlist(?:_detail)?/)(\\d+)").matcher(url);
        if(!m.find())throw new IOException();
        String id=m.group(1);
        if(host.equals("music.163.com")||host.equals("y.music.163.com")){
            JSONObject p=obj(get(NET+"v6/playlist/detail?id="+id+"&n=300&s=0"),"playlist");
            JSONArray ids=arr(p,"trackIds"),songs=arr(p,"tracks");
            if(ids.length()>songs.length()){
                StringJoiner all=new StringJoiner(",","[","]");
                for(int i=0;i<Math.min(300,ids.length());i++)all.add(ids.getJSONObject(i).getString("id"));
                try{JSONArray more=arr(post(NET+"song/detail","ids="+enc(all.toString())),"songs"); if(more.length()>songs.length())songs=more;}catch(Exception ignored){}
            }
            return parse(0,songs,false);
        }
        if(host.equals("kuwo.cn")||host.equals("m.kuwo.cn")||host.equals("www.kuwo.cn")){
            JSONObject d=obj(get("https://m.kuwo.cn/newh5app/wapi/api/www/playlist/playListInfo?pid="+id+"&pn=1&rn=300"),"data");
            return parse(1,arr(d,d.has("musicList")?"musicList":"list"),false);
        }
        if(host.equals("y.qq.com"))
            return parse(9,arr(first(arr(get("https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&format=json&disstid="+id),"cdlist")),"songlist"),false);
        throw new IOException();
    }
    static String five(Track t)throws Exception{
        String[] a=t.id.split(":");return "?songid="+enc(a[0])+"&songtype="+enc(a[1]);
    }
    static String resolve(Track t,boolean lossless)throws Exception{
        String id=enc(t.id);
        switch(t.source){
            case 0:{
                String form="ids=%5B"+id+"%5D&level="+(lossless?"lossless":"exhigh")+"&encodeType="+(lossless?"flac":"mp3");
                try {
                    JSONObject d=first(arr(post(NET+"song/enhance/player/url/v1?"+form,form),"data"));
                    if(d.isNull("freeTrialInfo")&&!val(d,"url").isEmpty())return secure(val(d,"url"));
                }catch(Exception ignored){}
                if(lossless)return resolve(t,false);
                return "https://music.163.com/song/media/outer/url?id="+id+".mp3";
            }
            case 1:
                for(String br:(lossless?new String[]{"2000kflac","320kmp3","128kmp3"}:new String[]{"320kmp3","128kmp3"})){
                    JSONObject d=obj(get("https://mobi.kuwo.cn/mobi.s?f=web&source=kwplayer_ar_5.1.0.0_B_jiakong_vh.apk&type=convert_url_with_sign&br="+br+"&rid="+id),"data");
                    if(!val(d,"rid").isEmpty()&&!val(d,"rid").equals(t.id))continue;
                    if(!val(d,"url").isEmpty())return secure(val(d,"url"));
                }
                break;
            case 2:{
                JSONObject d=obj(get(FIVE+"getSongUrl"+five(t)),"data");
                return secure(val(d,"squrl","squrl_backup","hqurl","hqurl_backup","lqurl"));
            }
            case 6:{
                JSONObject r=first(new JSONArray(raw(JAM+"tracks?id%5B%5D="+id)));
                String url=val(obj(r,"download"),"mp3");
                return secure(url.isEmpty()?val(obj(r,"stream"),"mp32","mp3"):url);
            }
            case 7:
                for(JSONObject item:fma(raw(t.link)))if(t.id.equals(val(item,"id")))return secure(val(item,"fileUrl"));
                break;
            case 9:
                for(String prefix:new String[]{"M800","M500"}){
                    JSONObject param=new JSONObject().put("guid","10000").put("songmid",new JSONArray().put(t.id)).put("songtype",new JSONArray().put(0))
                        .put("uin","0").put("loginflag",1).put("platform","20").put("filename",new JSONArray().put(prefix+t.id+t.id+".mp3"));
                    JSONObject req=new JSONObject().put("req_0",new JSONObject().put("module","vkey.GetVkeyServer").put("method","CgiGetVkey").put("param",param));
                    JSONObject info=obj(obj(get("https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data="+enc(req.toString())),"req_0"),"data");
                    String p=val(first(arr(info,"midurlinfo")),"purl");
                    if(!p.isEmpty())return secure(p.startsWith("http")?p:arr(info,"sip").optString(0)+p);
                }
                break;
            default:return secure(t.link);
        }
        throw new IOException("未提供公开音频");
    }
    static String lyrics(Track t){
        try{
            if(t.source==0)return val(obj(get(NET+"song/lyric?id="+enc(t.id)+"&lv=1&kv=1&tv=-1"),"lrc"),"lyric");
            if(t.source==1){
                JSONArray lines=arr(obj(get("https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId="+enc(t.id)),"data"),"lrclist");
                StringBuilder text=new StringBuilder();
                for(int i=0;i<lines.length();i++){
                    JSONObject l=lines.getJSONObject(i);double sec=l.optDouble("time",0);
                    text.append(String.format(Locale.US,"[%02d:%05.2f]%s\n",(int)sec/60,sec%60,val(l,"line")));
                }
                return text.toString();
            }
            if(t.source==2)return val(obj(get(FIVE+"newget"+five(t)),"data"),"dynamicWords");
            if(t.source==9)return val(get("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid="+enc(t.id)+"&format=json&nobase64=1&g_tk=5381"),"lyric");
        }catch(Exception ignored){}
        return "";
    }
}
