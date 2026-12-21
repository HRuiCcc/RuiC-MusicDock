package com.ruic.musicdock;

import java.util.*;
import java.util.regex.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class Track {
    final int source, duration;
    final String id, title, artist, cover, link, quality;
    Track(int source,String id,String title,String artist,int duration,String cover,String link,String quality) {
        this.source=source; this.id=id;
        this.title=clean(title,"未知曲目"); this.artist=clean(artist,Sources.names[source]);
        this.duration=Math.max(0,duration); this.cover=cover; this.link=link; this.quality=quality;
    }
    String key(){return source+"-"+UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));}
    String label(){return Sources.names[source]+(duration>0?"  ·  "+clock(duration):"");}
    static String clock(int sec){return String.format(Locale.US,"%d:%02d",sec/60,sec%60);}
    static String clean(String s,String fallback) {
        String t=s.replaceAll("<[^>]*>","").replace("&amp;","&").replace("&#039;","'")
            .replace("&quot;","\"").replace("&nbsp;"," ").replace("\\u0026","&").trim();
        return t.isEmpty()?fallback:t;
    }
    String encode(){
        return new JSONArray().put(source).put(id).put(title).put(artist).put(duration).put(cover).put(link).put(quality).toString();
    }
    static Track decode(String json) throws JSONException {
        JSONArray a=new JSONArray(json);
        return new Track(a.getInt(0),a.getString(1),a.getString(2),a.getString(3),a.getInt(4),a.getString(5),a.getString(6),a.getString(7));
    }
    static TreeMap<Integer,String> lines(String lrc) {
        TreeMap<Integer,String> result=new TreeMap<>();
        Pattern stamp=Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
        Matcher shift=Pattern.compile("(?i)\\[offset:\\s*([+-]?\\d{1,8})\\]").matcher(lrc);
        int offset=shift.find()?Integer.parseInt(shift.group(1)):0;
        for(String line:lrc.split("\n")){
            Matcher m=stamp.matcher(line);
            String words=m.replaceAll("").trim();
            if(words.isEmpty())continue;
            m.reset();
            while(m.find()){
                String f=m.group(3);
                int ms=f==null?0:Integer.parseInt((f+"000").substring(0,3));
                int at=Math.max(0,60000*Integer.parseInt(m.group(1))+1000*Integer.parseInt(m.group(2))+ms-offset);
                String prev=result.get(at);
                result.put(at,prev==null||prev.equals(words)?words:prev+" / "+words);
            }
        }
        return result;
    }
}
