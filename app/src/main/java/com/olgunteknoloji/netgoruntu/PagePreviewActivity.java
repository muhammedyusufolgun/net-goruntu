package com.olgunteknoloji.netgoruntu;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.http.SslError;
import android.os.Bundle;
import android.view.Gravity;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;
import java.net.URL;
import java.util.*;
import org.json.JSONArray;

/** User-initiated public page browsing. Only explicitly declared direct file URLs
 * are selectable; no player interception, stream assembly, session forwarding,
 * Javascript bridge, frame capture or encrypted-media access. */
public final class PagePreviewActivity extends Activity {
    static final String EXTRA_ENTERED="link_entered",EXTRA_PAGE="link_page",EXTRA_MEDIA="link_media",EXTRA_PICK="link_pick";
    private WebView web;private TextView status;private Button inspect;
    private URL entry,page;private boolean ready,closed;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Button button(String label,int color,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(label);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));b.setOnClickListener(v->action.run());return b;}
    private static URL safe(String value){
        try{URL u=LinkSource.address(value);return YoutubeLink.isYoutube(u)||YoutubeLink.isDelivery(u)?null:u;}
        catch(Exception e){return null;}
    }
    private static WebResourceResponse blocked(){return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        entry=safe(getIntent().getStringExtra(EXTRA_ENTERED));page=safe(getIntent().getStringExtra(EXTRA_PAGE));if(entry==null||page==null){finish();return;}
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xfff8fafc);setContentView(root);
        TextView title=new TextView(this);title.setText("Video sayfası");title.setTextColor(Color.WHITE);title.setTypeface(null,android.graphics.Typeface.BOLD);title.setTextSize(19);title.setGravity(Gravity.CENTER);title.setPadding(dp(8),dp(12),dp(8),dp(12));title.setBackgroundColor(0xff12233c);root.addView(title,new LinearLayout.LayoutParams(-1,-2));
        status=new TextView(this);status.setTextColor(0xff334155);status.setTextSize(13);status.setPadding(dp(10),dp(6),dp(10),dp(6));status.setText("Sayfa hazırlanıyor…");root.addView(status,new LinearLayout.LayoutParams(-1,-2));
        FrameLayout panel=new FrameLayout(this);root.addView(panel,new LinearLayout.LayoutParams(-1,0,1));
        TextView note=new TextView(this);note.setTextSize(12);note.setTextColor(0xff475569);note.setPadding(dp(10),dp(5),dp(10),dp(4));note.setText("Videoyu sayfada açın, ardından Video bul düğmesine dokunun. Yalnız düzenleme yetkiniz olan açık video dosyalarını seçin.");root.addView(note,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout buttons=new LinearLayout(this);inspect=button("Video bul",0xff0284c7,this::inspect);inspect.setEnabled(false);
        Button file=button("Dosya Seç",0xff7652ac,()->{setResult(RESULT_OK,new Intent().putExtra(EXTRA_PICK,true));finish();});
        Button close=button("Kapat",0xff475569,this::finish);
        for(Button b:new Button[]{inspect,file,close})buttons.addView(b,new LinearLayout.LayoutParams(0,dp(52),1));
        root.addView(buttons,new LinearLayout.LayoutParams(-1,-2));
        try{
            web=new WebView(this);panel.addView(web,new FrameLayout.LayoutParams(-1,-1));
            WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setSafeBrowsingEnabled(true);settings.setMediaPlaybackRequiresUserGesture(true);settings.setSupportMultipleWindows(false);settings.setJavaScriptCanOpenWindowsAutomatically(false);settings.setSaveFormData(false);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebChromeClient(new WebChromeClient(){@Override public void onPermissionRequest(PermissionRequest request){request.deny();}});
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                    URL u=safe(request.getUrl().toString());
                    if(u==null)return true;
                    // A page preview is not a general authenticator or browser. Keep top-level navigation at the requested origin.
                    return request.isForMainFrame()&&!LinkSource.origin(page).equalsIgnoreCase(LinkSource.origin(u));
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request){
                    String url=request.getUrl().toString();
                    if(url.startsWith("data:")||url.startsWith("blob:"))return null;
                    URL u=safe(url);if(u==null)return blocked();
                    try{LinkSource.publicHost(u);return null;}catch(Exception e){return blocked();}
                }
                @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){ready=false;inspect.setEnabled(false);status.setText("Sayfa yükleniyor…");}
                @Override public void onPageFinished(WebView v,String url){
                    URL u=safe(url);ready=u!=null&&LinkSource.origin(page).equalsIgnoreCase(LinkSource.origin(u));inspect.setEnabled(ready);
                    if(ready)status.setText("Videoyu sayfada açın ve Video bul düğmesine dokunun.");
                }
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError error){if(r.isForMainFrame()){ready=false;inspect.setEnabled(false);status.setText("Sayfa yüklenemedi. Yetkili video dosyasını seçin.");}}
                @Override public void onReceivedSslError(WebView v,SslErrorHandler handler,SslError error){handler.cancel();ready=false;inspect.setEnabled(false);status.setText("HTTPS bağlantısı doğrulanamadı.");}
            });
            // No cookie, authorization or original browser headers are passed to the independent downloader.
            web.setDownloadListener((url,agent,disposition,mime,length)->{
                URL candidate=safe(url);if(LinkSource.directCandidate(candidate))choose(Collections.singletonList(candidate));
                else status.setText("Bu bağlantı açık bir video dosyası değil.");
            });
            new Thread(()->{try{LinkSource.publicHost(page);runOnUiThread(()->{if(!closed&&web!=null)web.loadUrl(page.toExternalForm());});}
                catch(Exception e){runOnUiThread(()->{if(!closed)status.setText("Sayfaya güvenli bağlantı kurulamadı.");});}},"page-host-check").start();
        }catch(RuntimeException e){status.setText("Cihazın web görüntüleyicisi kullanılamıyor. Dosya Seç ile devam edin.");}
    }
    private void inspect(){
        if(web==null||!ready)return;URL active=safe(web.getUrl());
        if(active==null||!LinkSource.origin(page).equalsIgnoreCase(LinkSource.origin(active)))return;
        inspect.setEnabled(false);status.setText("Sayfadaki açık video dosyaları aranıyor…");
        // Read only visible DOM media and download links. No scripts, player state, internal APIs or network requests.
        String js="(function(){var out=[];function add(v){if(typeof v==='string'&&v.length<=4096&&out.length<48&&!out.includes(v))out.push(v);}function visible(e){var r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width>0&&r.height>0&&s.display!=='none'&&s.visibility!=='hidden';}for(var v of document.querySelectorAll('video')){if(!visible(v)||v.mediaKeys)continue;add(v.getAttribute('src'));add(v.currentSrc);for(var s of v.querySelectorAll('source'))add(s.getAttribute('src'));}for(var a of document.querySelectorAll('a[href]')){if(!visible(a))continue;if(a.hasAttribute('download')||/\\.(mp4|m4v|mkv|webm|avi|mov|mpeg|mpg|ts)(?:[?#]|$)/i.test(a.href))add(a.href);}return out;})()";
        web.evaluateJavascript(js,value->{
            if(closed||web==null)return;inspect.setEnabled(ready);
            LinkedHashMap<String,URL> found=new LinkedHashMap<>();
            try{JSONArray values=new JSONArray(value);for(int i=0;i<values.length()&&found.size()<LinkSource.MAX_CHOICES;i++){
                URL u=LinkSource.resolve(active,values.optString(i,""));if(LinkSource.directCandidate(u))found.putIfAbsent(u.toExternalForm(),u);
            }}catch(Exception ignored){}
            if(found.isEmpty()){status.setText("Açık video dosyası bulunamadı. Canlı/korumalı akışlar, oturum ve ayrı akış listeleri işlenmez. Yetkili MP4 dosyasını seçebilirsiniz.");return;}
            choose(new ArrayList<>(found.values()));
        });
    }
    private void choose(List<URL> items){
        if(closed||items.isEmpty())return;
        String[] labels=new String[items.size()];for(int i=0;i<labels.length;i++)labels[i]=LinkSource.name(items.get(i),"")+"\n"+LinkSource.origin(items.get(i));
        new AlertDialog.Builder(this).setTitle("İncelenecek video").setItems(labels,(d,i)->{
            URL u=items.get(i);new AlertDialog.Builder(this).setTitle("Kare incelemesine aktar").setMessage("Seçilen dosya HTTPS ile indirilecek, özeti alınacak ve yerel olarak işlenecek. Bu videoyu düzenleme yetkiniz varsa devam edin.").setPositiveButton("İncele",(x,y)->{
                Intent result=new Intent().putExtra(EXTRA_ENTERED,entry.toExternalForm()).putExtra(EXTRA_MEDIA,u.toExternalForm());setResult(RESULT_OK,result);finish();
            }).setNegativeButton("Vazgeç",null).show();
        }).setNegativeButton("Vazgeç",null).show();
    }
    @Override protected void onPause(){if(web!=null)web.onPause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(web!=null)web.onResume();}
    @Override protected void onDestroy(){closed=true;if(web!=null){web.stopLoading();web.loadUrl("about:blank");web.destroy();web=null;}super.onDestroy();}
}
