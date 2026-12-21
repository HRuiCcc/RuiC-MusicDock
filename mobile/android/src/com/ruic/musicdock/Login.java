package com.ruic.musicdock;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;

public final class Login extends Activity {
    JSONObject site;
    WebView web;
    TextView status,domain;
    ProgressBar progress;
    String script;
    int generation;
    boolean active,ready;
    final Runnable inspect=()->observe(false);

    int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    TextView label(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        t.setSingleLine();t.setGravity(Gravity.CENTER);return t;
    }
    void button(LinearLayout bar,String value,Runnable action){
        TextView t=label(value,15,0xffffd6a4);t.setOnClickListener(v->action.run());
        bar.addView(t,new LinearLayout.LayoutParams(0,dp(51),1));
    }
    @Override @SuppressLint("SetJavaScriptEnabled")
    protected void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        try{
            JSONArray sites=Accounts.sites(this);
            for(int i=0;i<sites.length();i++){
                JSONObject p=sites.getJSONObject(i);
                if(p.getString("id").equals(getIntent().getStringExtra("site")))site=p;
            }
            if(site==null){finish();return;}
            script=Accounts.asset(this,"account-ui.js")+"("+JSONObject.quote(site.getString("id"))+",";
            LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(0xff10121b);
            if(Build.VERSION.SDK_INT>=30){
                getWindow().setDecorFitsSystemWindows(false);
                root.setOnApplyWindowInsetsListener((v,i)->{
                    Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                    v.setPadding(b.left,b.top,b.right,b.bottom);return i;
                });
            }
            domain=label("",15,0xfff3f5ff);root.addView(domain,-1,dp(37));
            status=label("正在打开官网…",12,0xffb4bdd0);root.addView(status,-1,dp(27));
            progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            root.addView(progress,-1,dp(3));
            web=new WebView(this);web.setSaveEnabled(false);
            root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
            LinearLayout bar=new LinearLayout(this);root.addView(bar,-1,dp(51));
            button(bar,"返回",()->{if(web.canGoBack())web.goBack();else finish();});
            button(bar,"官网登录",()->observe(true));
            button(bar,"刷新",()->web.reload());
            button(bar,"完成",this::finish);
            setContentView(root);
            WebSettings s=web.getSettings();
            s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);
            s.setBuiltInZoomControls(true);s.setDisplayZoomControls(false);
            s.setUserAgentString(s.getUserAgentString().replaceAll("[(]Linux; Android[^)]*[)]","(X11; Linux x86_64)").replace(" Mobile "," "));
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebChromeClient(new WebChromeClient(){
                public void onProgressChanged(WebView v,int pct){
                    progress.setProgress(pct);progress.setVisibility(pct==100?View.INVISIBLE:View.VISIBLE);
                }
            });
            web.setWebViewClient(new WebViewClient(){
                public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                    if(!r.isForMainFrame())return false;
                    if(Accounts.allowed(site,r.getUrl()))return false;
                    status.setText("已阻止站外跳转，可返回后改用官方 App");return true;
                }
                public void onPageStarted(WebView v,String u,Bitmap favicon){
                    generation++;ready=false;v.removeCallbacks(inspect);
                    Uri uri=Uri.parse(u);
                    if(!Accounts.allowed(site,uri)){v.stopLoading();status.setText("已阻止非官方页面");return;}
                    domain.setText(site.optString("name")+"  ·  "+uri.getHost());status.setText("正在打开官网…");
                }
                public void onPageFinished(WebView v,String u){
                    if(!u.equals(v.getUrl())||!Accounts.allowed(site,Uri.parse(u)))return;
                    ready=true;observe(false);
                }
                public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                    if(r.isForMainFrame())status.setText("页面加载失败，请刷新或改用系统浏览器");
                }
            });
            web.loadUrl(site.getString("url"));
        }catch(Exception e){Toast.makeText(this,"系统网页组件不可用，请改用外部登录",Toast.LENGTH_LONG).show();finish();}
    }
    void observe(boolean openLogin){
        if(!active||!ready||web==null||web.getUrl()==null||!Accounts.allowed(site,Uri.parse(web.getUrl())))return;
        web.removeCallbacks(inspect);
        int id=++generation;
        web.evaluateJavascript(script+openLogin+")",result->{
            if(!active||web==null||generation!=id)return;
            Dock app=(Dock)getApplication();
            String key=Accounts.webKey(site);
            if("1".equals(result)){
                if(System.currentTimeMillis()-app.prefs.getLong(key,0)>60000)
                    app.prefs.edit().putLong(key,System.currentTimeMillis()).apply();
                status.setText("官网已登录 · 有效期由平台决定");
            }else if("-1".equals(result)){
                app.prefs.edit().remove(key).apply();
                status.setText("请在官网完成登录 · 可双指缩放");
            }else status.setText("请以官网显示为准 · 可双指缩放");
            web.postDelayed(inspect,"1".equals(result)?8000:2300);
        });
    }
    @Override protected void onResume(){super.onResume();active=true;if(web!=null){web.onResume();observe(false);}}
    @Override protected void onPause(){
        active=false;generation++;
        if(web!=null){web.removeCallbacks(inspect);web.onPause();CookieManager.getInstance().flush();}
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(web!=null){
            web.stopLoading();web.setWebChromeClient(null);web.setWebViewClient(new WebViewClient());
            if(web.getParent() instanceof ViewGroup)((ViewGroup)web.getParent()).removeView(web);
            web.destroy();web=null;
        }
        super.onDestroy();
    }
}
