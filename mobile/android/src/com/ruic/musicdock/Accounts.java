package com.ruic.musicdock;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.graphics.drawable.InsetDrawable;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.text.DateFormat;
import java.util.*;
import org.json.*;

final class Accounts {
    static final int WEB=31;
    static final String[] IDENTITY={"open.weixin.qq.com","graph.qq.com","ptlogin2.qq.com","oauth.weibo.com"};
    static String asset(Context c,String path) throws IOException {
        try(InputStream in=c.getAssets().open(path); ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[4096]; int n;
            while((n=in.read(b))>0)out.write(b,0,n);
            return out.toString("UTF-8");
        }
    }
    static JSONArray sites(Context c) throws Exception {return new JSONArray(asset(c,"accounts.json"));}
    static boolean allowed(JSONObject site,Uri uri){
        if(uri==null || !"https".equals(uri.getScheme()) || uri.getHost()==null
            || !uri.getHost().equals(uri.getEncodedAuthority()) || !uri.getHost().matches("[a-zA-Z0-9.-]+"))return false;
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        JSONArray domains=site.optJSONArray("hosts");
        for(int i=0;i<domains.length();i++)if(matches(host,domains.optString(i)))return true;
        for(String d:IDENTITY)if(matches(host,d))return true;
        return false;
    }
    static boolean matches(String host,String domain){return host.equals(domain)||host.endsWith("."+domain);}
    static String webKey(JSONObject s){return "lastWebLogin."+s.optString("id");}
    static String webStatus(Main a,JSONObject site){
        long date=a.app.prefs.getLong(webKey(site),0);
        return date>0?"上次已登录 · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(date)):"尚未确认登录";
    }
    static void display(Main a,AlertDialog dialog){
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(a.shape(0xff11141e,a.line,24),a.dp(19),a.dp(16),a.dp(19),a.dp(16)));
        dialog.show();
    }
    static void show(Main a){
        try{
            JSONArray sites=sites(a);
            ScrollView scroll=new ScrollView(a);
            LinearLayout list=a.stack(true);a.pad(list,20,6);scroll.addView(list);
            TextView info=a.add(list,a.text("在音乐坞内登录，系统会保存官网允许保留的会话。外部登录由对应 App 或浏览器管理。",13,a.muted,false),-1,-2,0);
            info.setSingleLine(false);info.setLineSpacing(a.dp(3),1);
            AlertDialog dialog=new AlertDialog.Builder(a).setTitle("账号与登录").setView(scroll)
                .setPositiveButton("完成",null)
                .setNeutralButton("清除站内登录",(d,w)->confirmClear(a,sites)).create();
            for(int i=0;i<sites.length();i++){
                JSONObject s=sites.getJSONObject(i);
                a.space(list,0,9);
                LinearLayout row=a.add(list,a.stack(false),-1,70,0);a.pad(row,14,0);
                row.setBackground(a.glass(0xff262933,0xff171b25,17));
                LinearLayout labels=a.add(row,a.stack(true),0,-2,1);
                a.add(labels,a.text(s.optString("name"),16,a.white,true),-1,26,0);
                String status=Auth.status(a,s);
                a.add(labels,a.text(status.isEmpty()?webStatus(a,s):status,12,a.muted,false),-1,23,0);
                a.add(row,a.text("管理  〉",13,a.gold,true),-2,-2,0);
                row.setOnClickListener(v->{dialog.dismiss();actions(a,s);});
            }
            display(a,dialog);
        } catch(Exception ex){a.app.say("无法加载平台配置");}
    }
    static void actions(Main a,JSONObject site){
        String id=site.optString("id"), name=site.optString("name");
        boolean oauth=Auth.config(site)!=null;
        List<String> items=new ArrayList<>();
        if(oauth)items.add("授权音乐坞");
        items.add("在音乐坞内登录 / 查看");
        items.add("打开官方 App 或浏览器");
        if(oauth)items.add("移除本机授权");
        display(a,new AlertDialog.Builder(a).setTitle(name).setItems(items.toArray(new String[0]),(d,index)->{
            int option=oauth?index-1:index;
            if(option==-1){Auth.begin(a,site);return;}
            if(option==0){
                a.startActivityForResult(new Intent(a,Login.class).putExtra("site",id),WEB);
            }else if(option==1){
                if(!external(a,site,Uri.parse(site.optString("url")),true)){
                    a.app.say("未找到官方 App 或浏览器，已改用站内官网");
                    a.startActivityForResult(new Intent(a,Login.class).putExtra("site",id),WEB);
                }
            }else new AlertDialog.Builder(a).setTitle("移除本机授权？")
                .setMessage("将删除本机保存的令牌。要撤销平台授权，请前往该平台的账号设置。")
                .setPositiveButton("移除",(x,w)->{Auth.remove(a,id);show(a);}).setNegativeButton("取消",null).show();
        }).setNegativeButton("返回",(d,w)->show(a)).create());
    }
    static boolean external(Main a,JSONObject s,Uri url,boolean home){
        String pkg=s.optString("package");
        Intent jump=new Intent(Intent.ACTION_VIEW,url).addCategory(Intent.CATEGORY_BROWSABLE);
        // A direct app launch is useful for the homepage only. Never discard an authorization URL.
        if(home){
            try{a.startActivity(new Intent(jump).setPackage(pkg));return true;}catch(RuntimeException ignored){}
            try{
                Intent launch=a.getPackageManager().getLaunchIntentForPackage(pkg);
                if(launch!=null){a.startActivity(launch);return true;}
            }catch(RuntimeException ignored){}
        }
        try{a.startActivity(jump);return true;}catch(RuntimeException ignored){return false;}
    }
    static void clearWeb(android.app.Activity a,JSONArray sites,Runnable done){
        CookieManager jar=CookieManager.getInstance();
        WebStorage.getInstance().deleteAllData();
        WebView cache=new WebView(a);cache.clearCache(true);cache.destroy();
        jar.removeAllCookies(ok->{
            jar.flush();
            SharedPreferences.Editor edit=a.getSharedPreferences("dock",0).edit();
            for(int i=0;i<sites.length();i++)edit.remove(webKey(sites.optJSONObject(i)));
            edit.apply();
            done.run();
        });
    }
    static void confirmClear(Main a,JSONArray sites){
        display(a,new AlertDialog.Builder(a).setTitle("清除全部站内登录？")
            .setMessage("这会清除五个平台在音乐坞内的网页会话和站点数据。外部 App、浏览器、授权令牌和本地音乐均保留。")
            .setPositiveButton("清除",(d,w)->{
                try{
                    clearWeb(a,sites,()->{
                        a.app.say("已清除站内登录");
                        if(!a.isFinishing()&&!a.isDestroyed())show(a);
                    });
                }catch(RuntimeException e){a.app.say("系统网页组件不可用，未完成清除");}
            }).setNegativeButton("取消",(d,w)->show(a)).create());
    }
    static void receive(Main a,Intent intent){
        if(intent==null || !Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData()==null)return;
        Uri callback=intent.getData();
        intent.setData(null);
        Auth.receive(a,callback);
    }
}
