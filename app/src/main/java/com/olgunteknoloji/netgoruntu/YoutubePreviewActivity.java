package com.olgunteknoloji.netgoruntu;

import android.app.Activity;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.*;
import java.util.Collections;

/** Official online viewing only. Never exposes player frames to the evidence engine. */
public final class YoutubePreviewActivity extends Activity {
    static final String EXTRA_ID="youtube_video_id";
    private WebView web;
    private FrameLayout root;private LinearLayout layout;private View full;private WebChromeClient.CustomViewCallback fullCallback;private int oldSystemUi;
    private TextView status;
    private String id;
    private boolean reload,initialLoad;
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView message(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;
    }
    private Button action(String name,int color,Runnable task){
        Button b=new Button(this);b.setAllCaps(false);b.setText(name);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));b.setOnClickListener(v->task.run());return b;
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        id=getIntent().getStringExtra(EXTRA_ID);
        if(!YoutubeLink.validId(id)){finish();return;}
        root=new FrameLayout(this);layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setBackgroundColor(0xfff8fafc);root.addView(layout,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
        TextView heading=message("YouTube • Çevrimiçi Önizleme",18,Color.WHITE);heading.setGravity(Gravity.CENTER);heading.setBackgroundColor(0xff12233c);heading.setPadding(dp(8),dp(10),dp(8),dp(10));layout.addView(heading,new LinearLayout.LayoutParams(-1,-2));
        FrameLayout panel=new FrameLayout(this);panel.setBackgroundColor(Color.BLACK);panel.setMinimumHeight(dp(200));layout.addView(panel,new LinearLayout.LayoutParams(-1,0,1));
        status=message("Oynatıcı hazırlanıyor…",13,0xff334155);status.setPadding(dp(12),dp(8),dp(12),0);layout.addView(status,new LinearLayout.LayoutParams(-1,-2));
        TextView note=message("Bu oynatıcı yalnız izleme içindir. Netlik, plaka ve MP4 kaydı için yetkili kaynak dosyasını seçin. Kendi yüklemenizse YouTube Studio’da İndir seçeneğini kullanın.",12,0xff475569);note.setPadding(dp(12),dp(5),dp(12),dp(3));layout.addView(note,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout buttons=new LinearLayout(this);buttons.setPadding(dp(5),0,dp(5),dp(4));
        Button external=action("YouTube’da aç",0xff0369a1,this::openExternal);
        Button file=action("Dosyayla incele",0xff7652ac,()->{setResult(RESULT_OK);finish();});
        Button back=action("Kapat",0xff475569,this::finish);
        for(Button b:new Button[]{external,file,back}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),b==file?1.55f:b==external?1.25f:0.8f);buttons.addView(b,lp);}
        layout.addView(buttons,new LinearLayout.LayoutParams(-1,-2));
        try{
            web=new WebView(this);panel.addView(web,new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
            WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setMediaPlaybackRequiresUserGesture(true);s.setSupportMultipleWindows(false);s.setSafeBrowsingEnabled(true);
            s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSaveFormData(false);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                    if(!request.isForMainFrame())return false;
                    Uri uri=request.getUrl();String scheme=uri.getScheme();
                    if("about".equals(scheme))return false;
                    // Only the official player may remain in this web surface.
                    if("https".equals(scheme)&&"www.youtube.com".equals(uri.getHost())&&("/embed/"+id).equals(uri.getPath()))return false;
                    if(request.hasGesture()){
                        if("https".equals(scheme)&&("www.youtube.com".equals(uri.getHost())||"youtube.com".equals(uri.getHost())||"m.youtube.com".equals(uri.getHost())))openExternal(uri);
                        else status.setText("Bu oynatıcıdaki bağlantıyı YouTube uygulamasında açabilirsiniz.");
                    }
                    return true;
                }
                @Override public void onPageFinished(WebView view,String url){
                    if(initialLoad&&url!=null&&url.startsWith("https://www.youtube.com/embed/")){initialLoad=false;status.setText("Video üzerindeki oynat düğmesine dokunun. Oynatılmazsa YouTube’da aç seçeneğini kullanın.");}
                }
                @Override public void onReceivedError(WebView view,WebResourceRequest request,WebResourceError error){
                    if(request.isForMainFrame()){initialLoad=false;status.setText("Oynatıcı yüklenemedi. YouTube’da aç seçeneğini kullanın.");}
                }
                @Override public void onReceivedHttpError(WebView view,WebResourceRequest request,WebResourceResponse error){
                    if(request.isForMainFrame()){initialLoad=false;status.setText("YouTube oynatıcıya erişim sağlanamadı. YouTube’da aç seçeneğini kullanın.");}
                }
                @Override public void onReceivedSslError(WebView view,SslErrorHandler handler,SslError error){handler.cancel();initialLoad=false;status.setText("Güvenli bağlantı doğrulanamadı. YouTube’da aç seçeneğini kullanın.");}
            });
            // No JS bridge, extraction, injected DOM, overlay or modified player controls.
            web.setWebChromeClient(new WebChromeClient(){
                @Override public void onShowCustomView(View view,CustomViewCallback callback){
                    if(full!=null){callback.onCustomViewHidden();return;}
                    full=view;fullCallback=callback;oldSystemUi=getWindow().getDecorView().getSystemUiVisibility();
                    layout.setVisibility(View.GONE);root.addView(view,new FrameLayout.LayoutParams(-1,-1));
                    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                }
                @Override public void onHideCustomView(){hideFull();}
            });
            loadPlayer();
        }catch(RuntimeException e){status.setText("Cihazın web oynatıcısı kullanılamıyor. YouTube’da aç seçeneği kullanılabilir.");}
    }
    private void loadPlayer(){
        if(web==null)return;
        initialLoad=true;reload=false;status.setText("Oynatıcı hazırlanıyor…");
        // Google documents Android loadUrl + Referer with the actual app ID.
        web.loadUrl(YoutubeLink.embed(id),Collections.singletonMap("Referer","https://"+getPackageName()+"/"));
    }
    private void hideFull(){
        if(full==null)return;
        View view=full;WebChromeClient.CustomViewCallback callback=fullCallback;full=null;fullCallback=null;
        root.removeView(view);layout.setVisibility(View.VISIBLE);getWindow().getDecorView().setSystemUiVisibility(oldSystemUi);
        if(callback!=null)callback.onCustomViewHidden();
    }
    @Override public void onBackPressed(){if(full!=null)hideFull();else super.onBackPressed();}
    private void openExternal(){openExternal(Uri.parse(YoutubeLink.watch(id)));}
    private void openExternal(Uri target){
        try{startActivity(new Intent(Intent.ACTION_VIEW,target));}
        catch(ActivityNotFoundException e){status.setText("YouTube veya web tarayıcısı bulunamadı.");}
    }
    @Override protected void onResume(){super.onResume();if(web!=null){web.onResume();if(reload)loadPlayer();}}
    @Override protected void onPause(){
        // Online playback must not continue in the background.
        hideFull();if(web!=null){initialLoad=false;reload=!isFinishing();web.stopLoading();web.loadUrl("about:blank");web.onPause();}
        super.onPause();
    }
    @Override protected void onDestroy(){
        hideFull();if(web!=null){web.stopLoading();if(web.getParent() instanceof ViewGroup)((ViewGroup)web.getParent()).removeView(web);web.destroy();web=null;}
        super.onDestroy();
    }
}
