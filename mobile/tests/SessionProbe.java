package com.ruic.musicdock;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.widget.TextView;
import org.json.*;

// Compiled only in a separate, networkless test package. No account or external traffic.
public final class SessionProbe extends Activity {
    static final String DUMMY="https://fixture.invalid/";
    static void check(boolean ok){if(!ok)throw new AssertionError("account regression");}
    TextView screen;
    void done(String phase){
        screen.setText("PASS "+phase);
        android.util.Log.i("DockSessionProbe","PASS "+phase);
    }
    public void onCreate(Bundle b){
        super.onCreate(b);
        screen=new TextView(this);setContentView(screen);
        try{
            String phase=getIntent().getStringExtra("phase");
            TrackTest.main(new String[0]);
            JSONArray sites=Accounts.sites(this);
            check(sites.length()==5);
            for(int i=0;i<sites.length();i++){
                JSONObject p=sites.getJSONObject(i);
                check(Accounts.allowed(p,Uri.parse(p.getString("url"))));
                for(String bad:new String[]{"http://music.163.com","https://music.163.com.evil.org","https://user@music.163.com","file:///tmp","https://evil.org:80/"})
                    check(!Accounts.allowed(p,Uri.parse(bad)));
            }
            JSONObject p=new JSONObject("{'hosts':['fixture.invalid'],'android':{'clientID':'sample','authorize':'https://fixture.invalid/authorize','token':'https://fixture.invalid/token'}}");
            check(Auth.config(p)!=null);
            check(Auth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
            JSONObject pending=new JSONObject().put("start",10L).put("state","test");
            String callback=Auth.BACK+"fixture";
            Uri ok=Uri.parse(callback+"?state=test&code=dummy");
            check(Auth.valid(ok,"fixture",pending,20L)&&!Auth.valid(ok,"fixture",pending,600011L));
            for(String suffix:new String[]{"x?state=test","?state=test&state=test","?state=wrong","?code=x","?state=test#x","?state=test&code=a&code=b"})
                check(!Auth.valid(Uri.parse(callback+suffix),"fixture",pending,11L));
            try{Auth.grant(new JSONObject(),"unit",0);throw new AssertionError();}catch(java.io.IOException expected){}
            CookieManager jar=CookieManager.getInstance();
            String key=Accounts.webKey(sites.getJSONObject(0));
            android.content.SharedPreferences store=getSharedPreferences("dock",0);
            switch(phase){
                case "write":
                    JSONObject test=Auth.grant(new JSONObject("{'access_token':'synthetic-test-only','token_type':'Bearer','expires_in':3600}"),"unit",0);
                    Auth.write(this,"fixture",test);
                    check(!Auth.vault(this).getString("fixture","").contains("synthetic-test-only"));
                    store.edit().putLong(key,101L).commit();
                    jar.setCookie(DUMMY,"local_only=1; Path=/; Max-Age=1800; Secure; HttpOnly",success->{
                        check(success);jar.flush();done("write");
                    });
                    break;
                case "restore":
                    check("local_only=1".equals(jar.getCookie(DUMMY)));
                    check(store.getLong(key,0)==101L);
                    JSONObject grant=Auth.read(this,"fixture");
                    check(grant.getLong("expires")==3600000&&grant.getString("access").equals("synthetic-test-only"));
                    Auth.vault(this).edit().putString("other",Auth.vault(this).getString("fixture",null)).commit();
                    try{Auth.read(this,"other");throw new AssertionError();}catch(java.security.GeneralSecurityException expected){}
                    Accounts.clearWeb(this,sites,()->{
                        check(jar.getCookie(DUMMY)==null && !store.contains(key));
                        check(Auth.vault(this).contains("fixture"));
                        Auth.vault(this).edit().clear().commit();
                        done("restore");
                    });
                    break;
                case "cleared":
                    check(jar.getCookie(DUMMY)==null && !store.contains(key)&&Auth.read(this,"fixture")==null);
                    done("cleared");break;
                default: throw new AssertionError();
            }
        }catch(Exception e){throw new RuntimeException(e);}
    }
}
