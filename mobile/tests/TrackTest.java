package com.ruic.musicdock;

import java.util.TreeMap;
import org.json.*;

public class TrackTest {
    public static void main(String[] args) throws Exception {
        TreeMap<Integer,String> lrc=Track.lines("[offset:120]\n[00:01.2][00:03:50]海风\n[00:01.20]Wind");
        check(lrc.size()==2 && lrc.containsKey(3380) && "海风 / Wind".equals(lrc.get(1080)));
        JSONArray net=new JSONArray("[{\"id\":58,\"name\":\"潮汐\",\"artists\":[{\"name\":\"甲\"},{\"name\":\"乙\"}],\"duration\":61200}]");
        Track t=Sources.parse(0,net,true).get(0);
        check(t.duration==61 && t.artist.equals("甲 / 乙") && t.key().equals(Track.decode(t.encode()).key()));
        JSONArray kw=new JSONArray("[{'MUSICRID':'MUSIC_42','SONGNAME':'Piano','ARTIST':'歌手'}]");
        check(Sources.parse(1,kw,true).get(0).id.equals("42"));
        JSONArray cc=new JSONArray("[{'upload_id':1,'files':[{'file_name':'a.mp3','download_url':'https://example.org/a.mp3'},{'file_name':'a.flac','download_url':'https://example.org/a.flac'}]}]");
        check(Sources.parse(4,cc,true).get(0).quality.equals("FLAC"));
        check(Sources.parse(4,cc,false).get(0).quality.equals("MP3"));
        try{Sources.secure("file:///tmp/song");throw new AssertionError();}catch(java.io.IOException expected){}
        System.out.println("MusicDock Java core tests passed");
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
}
