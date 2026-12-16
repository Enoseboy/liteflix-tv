package app.liteflix.tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.ClientCertRequest;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import app.liteflix.tv.data.OfficialPage;

/** Unexported, single-document viewer. This WebView never loads the local UI or acquires its bridge. */
public final class OfficialPageActivity extends Activity {
    private static final String TICKET="channel-ticket";
    private static final class Pending {
        final String key=UUID.randomUUID().toString();
        final long until=SystemClock.elapsedRealtime()+30000;
        final Directory source;
        final String id;
        Pending(Directory snapshot,String channel){source=snapshot;id=channel;}
    }
    private static final AtomicReference<Pending> outstanding=new AtomicReference<>();

    static boolean launch(Activity owner,Directory source,String id){
        if(source.officialPage(id)==null || owner.isFinishing() || owner.isDestroyed())return false;
        Pending permit=new Pending(source,id);
        outstanding.set(permit);
        try {
            owner.startActivity(new Intent(owner,OfficialPageActivity.class).putExtra(TICKET,permit.key));
            return true;
        } catch(RuntimeException failed){
            outstanding.compareAndSet(permit,null);
            return false;
        }
    }

    private FrameLayout root;
    private TextView status;
    private Pending selected;
    private OfficialPage page;
    private WebView view;
    private boolean failed,paused;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable timeout=()->fail("官网暂时没有响应，请检查网络",false);

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        root=new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(8,17,26));
        status=new TextView(this);
        status.setTextSize(18);
        status.setTextColor(Color.WHITE);
        status.setBackgroundColor(0xe4091726);
        status.setGravity(Gravity.CENTER);
        int pad=(int)(getResources().getDisplayMetrics().density*16);
        status.setPadding(pad,pad,pad,pad);
        root.addView(status,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        setContentView(root);
        hideSystemBars();
        Pending grant=outstanding.get();
        String key=getIntent().getStringExtra(TICKET);
        if(grant==null || !grant.key.equals(key) || !outstanding.compareAndSet(grant,null)
                || SystemClock.elapsedRealtime()>=grant.until){
            fail("官网会话已结束，请返回重选",false);return;
        }
        selected=grant;
        load();
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars(){
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
    }

    @SuppressWarnings("deprecation")
    private void load(){
        if(selected==null || isFinishing() || isDestroyed())return;
        page=selected.source.officialPage(selected.id);
        if(page==null){selected=null;fail("频道信息已变化，请返回重选",false);return;}
        failed=false;
        status.setVisibility(View.VISIBLE);
        status.setLayoutParams(new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        status.setText(getString(R.string.official_loading,page.label(),page.host()));
        try{
            final WebView w=new WebView(this);
            view=w;
            w.setBackgroundColor(Color.rgb(8,17,26));
            WebView.setWebContentsDebuggingEnabled(false);
            WebSettings s=w.getSettings();
            s.setJavaScriptEnabled(false);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setSupportMultipleWindows(true);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setGeolocationEnabled(false);
            s.setSaveFormData(false);
            s.setDomStorageEnabled(false);
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            s.setMediaPlaybackRequiresUserGesture(true);
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
            if(Build.VERSION.SDK_INT>=26){
                s.setSafeBrowsingEnabled(true);
                w.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(w,false);
            w.setWebChromeClient(new WebChromeClient(){
                @Override public void onPermissionRequest(PermissionRequest r){r.deny();}
                @Override public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,android.os.Message result){
                    return false;
                }
                @Override public boolean onShowFileChooser(WebView v,android.webkit.ValueCallback<android.net.Uri[]> cb,
                        FileChooserParams params){cb.onReceiveValue(null);return true;}
            });
            w.setDownloadListener((url,ua,disposition,type,length)->blocked(w));
            w.setWebViewClient(Build.VERSION.SDK_INT>=26?new Modern(page):new Client(page));
            root.addView(w,0,new FrameLayout.LayoutParams(-1,-1));
            w.setFocusable(true);w.setFocusableInTouchMode(true);w.requestFocus();
            ui.postDelayed(timeout,15000);
            w.loadUrl(page.address());
        } catch(RuntimeException | LinkageError e){
            fail("电视网页组件不可用",false);
        }
    }

    private void blocked(WebView w){
        if(w==view && !failed)note(w,"只允许查看该频道官网，已阻止跳转");
    }

    private void note(WebView w,String message){
        if(w!=view || failed || isFinishing())return;
        status.setText(getString(R.string.official_exit,message));
        status.setVisibility(View.VISIBLE);
        ui.postDelayed(()->{if(view==w && !failed)status.setVisibility(View.GONE);},5200);
    }

    private void fail(String message,boolean gone){
        if(isFinishing() || isDestroyed())return;
        failed=true;
        drop(gone);
        status.setVisibility(View.VISIBLE);
        status.setLayoutParams(new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
        status.setText(getString(selected==null?R.string.official_failure:R.string.official_retry,message));
    }

    private void drop(boolean gone){
        ui.removeCallbacksAndMessages(null);
        WebView old=view;
        view=null;
        if(old==null)return;
        if(old.getParent()==root)root.removeView(old);
        if(!gone)try{old.stopLoading();}catch(RuntimeException ignored){}
        try{old.destroy();}catch(RuntimeException ignored){}
    }

    private class Client extends WebViewClient {
        final OfficialPage approved;
        Client(OfficialPage gate){approved=gate;}
        @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest request){
            boolean reject=!request.isForMainFrame() || !approved.acceptsDocument(request.getMethod(),request.getUrl().toString());
            if(reject)blocked(w);
            return reject;
        }
        @SuppressWarnings("deprecation")
        @Override public boolean shouldOverrideUrlLoading(WebView w,String url){
            boolean reject=!approved.acceptsDocument("GET",url);
            if(reject)blocked(w);
            return reject;
        }
        @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
            String url=r.getUrl().toString(),method=r.getMethod();
            if(r.isForMainFrame()?approved.acceptsDocument(method,url):approved.acceptsResource(method,url))return null;
            return new WebResourceResponse("text/plain","utf-8",403,"Blocked",java.util.Collections.emptyMap(),
                new ByteArrayInputStream(new byte[0]));
        }
        private void problem(WebView w,String why){
            ui.post(()->{if(w==view)fail(why,false);});
        }
        @Override public void onPageStarted(WebView w,String url,android.graphics.Bitmap icon){
            if(!approved.acceptsDocument("GET",url))problem(w,"非指定官网地址，已停止");
        }
        @Override public void onPageFinished(WebView w,String url){
            if(w!=view || failed)return;
            if(!approved.acceptsDocument("GET",url)){problem(w,"官网地址已变化");return;}
            ui.removeCallbacks(timeout);
            note(w,approved.host()+"  ·  仅显示官网页面，不代表直播已可用。若需要脚本、登录或触控，请返回");
        }
        @Override public void onReceivedError(WebView w,WebResourceRequest request,WebResourceError error){
            if(request.isForMainFrame())problem(w,"官网暂不可用，请检查网络");
        }
        @Override public void onReceivedHttpError(WebView w,WebResourceRequest request,WebResourceResponse response){
            if(request.isForMainFrame())problem(w,"官网暂不可用或访问受限");
        }
        @Override public void onReceivedSslError(WebView w,SslErrorHandler h,SslError e){
            h.cancel();problem(w,"无法验证官网安全证书");
        }
        @Override public void onReceivedHttpAuthRequest(WebView w,HttpAuthHandler h,String host,String realm){
            h.cancel();problem(w,"官网需要身份验证");
        }
        @Override public void onReceivedClientCertRequest(WebView w,ClientCertRequest r){
            r.cancel();problem(w,"官网需要客户端证书");
        }
    }

    @androidx.annotation.RequiresApi(26)
    private final class Modern extends Client {
        Modern(OfficialPage gate){super(gate);}
        @Override public boolean onRenderProcessGone(WebView w,android.webkit.RenderProcessGoneDetail d){
            if(w==view)fail("电视网页组件已中断",true);
            return true;
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int code=e.getKeyCode();
        if(code==KeyEvent.KEYCODE_BACK || code==KeyEvent.KEYCODE_ESCAPE){
            if(e.getAction()==KeyEvent.ACTION_UP && !e.isCanceled())finish();
            return true;
        }
        if(failed && selected!=null && (code==KeyEvent.KEYCODE_DPAD_CENTER || code==KeyEvent.KEYCODE_ENTER)){
            if(e.getAction()==KeyEvent.ACTION_UP && !e.isCanceled() && !paused)load();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override protected void onPause(){
        paused=true;
        if(view!=null)view.onPause();
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();paused=false;
        if(view!=null)view.onResume();
    }
    @Override protected void onDestroy(){
        drop(false);selected=null;
        super.onDestroy();
    }
}
