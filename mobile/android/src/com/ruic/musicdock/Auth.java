package com.ruic.musicdock;

import android.content.*;
import android.net.Uri;
import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

// Optional public-client OAuth grants. Only bundled platform registrations are trusted.
final class Auth {
    static final String KEY="MusicDock.v1", BACK="com.ruic.musicdock://oauth/";
    static final int FLAGS=Base64.NO_WRAP|Base64.URL_SAFE|Base64.NO_PADDING;
    static final long MAX_AGE=600000;
    static JSONObject config(JSONObject site){
        JSONObject c=site.optJSONObject("android");
        if(c==null||c.optString("clientID").trim().isEmpty())return null;
        for(String field:new String[]{"authorize","token"}){
            Uri u=Uri.parse(c.optString(field));
            if(!Accounts.allowed(site,u)||u.getEncodedQuery()!=null||u.getEncodedFragment()!=null)return null;
        }
        return c;
    }
    static String b64(byte[] data){return Base64.encodeToString(data,FLAGS);}
    static String random(){
        byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);return b64(bytes);
    }
    static String challenge(String verifier)throws Exception{
        return b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(UTF_8)));
    }
    private static SecretKey key()throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(store.containsAlias(KEY))return (SecretKey)store.getKey(KEY,null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    static SharedPreferences vault(Context c){return c.getSharedPreferences("oauth",Context.MODE_PRIVATE);}
    static synchronized void write(Context c,String name,JSONObject data)throws Exception{
        Cipher box=Cipher.getInstance("AES/GCM/NoPadding");
        box.init(Cipher.ENCRYPT_MODE,key());box.updateAAD(name.getBytes(UTF_8));
        byte[] ciphertext=box.doFinal(data.toString().getBytes(UTF_8));
        if(!vault(c).edit().putString(name,b64(box.getIV())+"."+b64(ciphertext)).commit())throw new IOException();
    }
    static synchronized JSONObject read(Context c,String name)throws Exception{
        String value=vault(c).getString(name,null);
        if(value==null)return null;
        int i=value.indexOf('.');
        Cipher box=Cipher.getInstance("AES/GCM/NoPadding");
        box.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(value.substring(0,i),FLAGS)));
        box.updateAAD(name.getBytes(UTF_8));
        return new JSONObject(new String(box.doFinal(Base64.decode(value.substring(i+1),FLAGS)),UTF_8));
    }
    static String status(Main a,JSONObject site){
        if(config(site)==null)return "";
        String name="grant."+site.optString("id");
        try{
            JSONObject value=read(a,name);
            if(value==null)return "";
            if(value.getLong("expires")<=System.currentTimeMillis()||
                !value.getString("client").equals(config(site).getString("clientID")))return "授权已过期，请重新授权";
            return "已授权音乐坞";
        }catch(Exception e){return "无法读取授权，请重新授权";}
    }
    static void remove(Main a,String id){
        vault(a).edit().remove("grant."+id).remove("pending."+id).remove("active."+id).apply();
    }
    static void begin(Main a,JSONObject site){
        JSONObject c=config(site);
        if(c==null)return;
        String id=site.optString("id");
        try{
            String nonce=random(),verifier=random(),client=c.getString("clientID");
            Uri.Builder url=Uri.parse(c.getString("authorize")).buildUpon()
                .appendQueryParameter("client_id",client).appendQueryParameter("response_type","code")
                .appendQueryParameter("redirect_uri",BACK+id).appendQueryParameter("state",nonce)
                .appendQueryParameter("code_challenge_method","S256").appendQueryParameter("code_challenge",challenge(verifier));
            if(!c.optString("scope").isEmpty())url.appendQueryParameter("scope",c.getString("scope"));
            vault(a).edit().remove("active."+id).apply();
            write(a,"pending."+id,new JSONObject().put("state",nonce).put("client",client)
                .put("verifier",verifier).put("start",System.currentTimeMillis()));
            if(!Accounts.external(a,site,url.build(),false)){
                vault(a).edit().remove("pending."+id).apply();a.app.say("找不到支持授权的应用或浏览器");
            }
        }catch(Exception e){a.app.say("无法安全保存授权请求");}
    }
    static boolean valid(Uri u,String id,JSONObject pending,long now){
        if(pending==null||u.isOpaque()||!u.toString().startsWith(BACK+id+"?")||u.getFragment()!=null
            ||u.getQueryParameters("state").size()!=1||u.getQueryParameters("code").size()>1)return false;
        long start=pending.optLong("start");
        return start<=now&&now-start<MAX_AGE&&!pending.optString("state").isEmpty()
            &&pending.optString("state").equals(u.getQueryParameter("state"));
    }
    static void receive(Main a,Uri u){
        if(u.isOpaque()||u.toString().length()>8192)return;
        try{
            JSONArray sites=Accounts.sites(a);
            for(int i=0;i<sites.length();i++){
                JSONObject s=sites.getJSONObject(i),c=config(s);
                String id=s.getString("id"),name="pending."+id;
                if(c==null||!u.toString().startsWith(BACK+id+"?"))continue;
                JSONObject p=read(a,name);
                if(!valid(u,id,p,System.currentTimeMillis())||!p.getString("client").equals(c.getString("clientID")))return;
                if(!vault(a).edit().remove(name).commit())return;
                String code=u.getQueryParameter("code");
                if(code==null||code.isEmpty()||u.getQueryParameter("error")!=null){a.app.say("授权已取消");return;}
                Dock app=a.app;
                String mark=random(),active="active."+id;
                vault(app).edit().putString(active,mark).apply();
                app.workers.execute(()->{
                    JSONObject grant=null;
                    try{grant=exchange(c,id,code,p.optString("verifier"));}catch(Exception ignored){}
                    final JSONObject result=grant;
                    app.ui.post(()->{
                        if(!mark.equals(vault(app).getString(active,null)))return;
                        vault(app).edit().remove(active).apply();
                        if(result==null){app.say("平台未返回有效授权，请重试");return;}
                        try{write(app,"grant."+id,result);app.say(s.optString("name")+"已授权");}
                        catch(Exception e){app.say("授权未能安全保存");}
                    });
                });
                return;
            }
        }catch(Exception e){a.app.say("授权请求已失效");}
    }
    static JSONObject exchange(JSONObject c,String id,String code,String verifier)throws Exception{
        String form="grant_type=authorization_code&client_id="+Sources.enc(c.getString("clientID"))+
            "&redirect_uri="+Sources.enc(BACK+id)+"&code="+Sources.enc(code)+"&code_verifier="+Sources.enc(verifier);
        HttpURLConnection conn=(HttpURLConnection)new URL(c.getString("token")).openConnection();
        try{
            conn.setConnectTimeout(8000);conn.setReadTimeout(12000);conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);conn.setDoOutput(true);conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
            conn.setRequestProperty("Accept","application/json");
            try(OutputStream out=conn.getOutputStream()){out.write(form.getBytes(UTF_8));}
            if(conn.getResponseCode()!=200)throw new IOException();
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] buf=new byte[2048];int n;
                while((n=in.read(buf))!=-1){if(bytes.size()+n>65536)throw new IOException();bytes.write(buf,0,n);}
                return grant(new JSONObject(bytes.toString("UTF-8")),c.getString("clientID"),System.currentTimeMillis());
            }
        }finally{conn.disconnect();}
    }
    static JSONObject grant(JSONObject response,String client,long now)throws Exception{
        long ttl=response.optLong("expires_in");
        if(response.has("error")||!"bearer".equalsIgnoreCase(response.optString("token_type"))
            ||!(response.opt("access_token") instanceof String)||response.getString("access_token").trim().isEmpty()
            ||ttl<=0||ttl>31536000)throw new IOException();
        return new JSONObject().put("access",response.getString("access_token")).put("expires",now+ttl*1000).put("client",client);
    }
}
