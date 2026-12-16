package app.liteflix.tv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;
import android.widget.Toast;
import app.liteflix.tv.data.ReleaseCheck;
import org.json.JSONObject;
import org.json.JSONArray;
import org.json.JSONException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** A single trusted packaged HTTPS origin; no proxy, no disk URL and no external Intent routing. */
public final class MainActivity extends Activity {
    private WebView web;
    private Directory directory;
    private Library library;
    private final AtomicBoolean opening=new AtomicBoolean();
    private final AtomicBoolean syncing=new AtomicBoolean();
    private final AtomicBoolean checking=new AtomicBoolean();
    private final AtomicBoolean clearing=new AtomicBoolean();
    private volatile String lastCheck="{\"state\":\"idle\"}";
    private volatile String lastClear="idle";
    private final ExecutorService releaseWorker=Executors.newSingleThreadExecutor();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean resumed, closing;
    private boolean ready;
    private long lastRefreshMs;
    private boolean cacheOpened;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (closing || !resumed || web==null) return;
            if (android.os.SystemClock.elapsedRealtime()-lastRefreshMs >= 1800000) refresh(false);
            web.postDelayed(this,60000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        directory = new Directory(getApplicationContext());
        library = new Library(this);
        try { openHome(); }
        catch (RuntimeException e) { failurePage(); }
    }

    private static void trace(String event) {
        if (BuildConfig.DEBUG) android.util.Log.i("LiteFlixTV",event);
    }

    private void failurePage() {
        trace("home-unavailable");
        ready=false;
        if (web != null) {
            web.removeJavascriptInterface("LiteFlixTV");
            web.destroy();
            web=null;
        }
        TextView t=new TextView(this);
        t.setText(R.string.webview_unavailable);
        t.setTextColor(Color.WHITE);
        t.setGravity(android.view.Gravity.CENTER);
        t.setTextSize(20);
        setContentView(t);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @SuppressWarnings("deprecation")
    private void openHome() {
        web = new WebView(this);
        web.setBackgroundColor(0xff0d1119);
        WebView.setWebContentsDebuggingEnabled(false);
        WebSettings s=web.getSettings();
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setGeolocationEnabled(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setBlockNetworkLoads(true);
        s.setDomStorageEnabled(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setJavaScriptEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public boolean shouldOverrideUrlLoading(WebView v,String url) { return true; }

            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String leaf=Policy.asset(r.getMethod(), r.getUrl().toString(), r.isForMainFrame());
                if (leaf != null) {
                    try {
                        String type=leaf.endsWith(".css")?"text/css":
                                leaf.endsWith(".js")?"application/javascript":"text/html";
                        return new WebResourceResponse(type,"UTF-8",200,"OK",
                                Collections.singletonMap("X-Content-Type-Options","nosniff"),getAssets().open(leaf));
                    } catch (IOException e) { /* reject, never fall through to network */ }
                }
                return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",
                        Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            }

            @Override public void onPageFinished(WebView v,String url) {
                if (closing || web!=v || !Policy.START.equals(url)) return;
                v.evaluateJavascript("!!window.LiteFlixTVHome",value -> {
                    if (closing || web!=v) return;
                    ready="true".equals(value);
                    if (!ready) { failurePage(); return; }
                    trace("home-ready");
                    v.requestFocus();
                    refresh(false);
                });
            }
        });
        web.addJavascriptInterface(new Bridge(),"LiteFlixTV");
        setContentView(web);
        web.loadUrl(Policy.START);
    }

    private boolean refresh(boolean force) {
        if (closing || !syncing.compareAndSet(false,true)) return false;
        try {
            worker.execute(() -> refreshInBackground(force));
        } catch (java.util.concurrent.RejectedExecutionException stopped) {
            syncing.set(false);
            return false;
        }
        return true;
    }

    private void refreshInBackground(boolean force) {
        try {
            if(!cacheOpened) {
                directory.open();
                cacheOpened=true;
                runOnUiThread(() -> tell("changed"));
            }
            directory.refresh(force);
            trace("catalog-refreshed");
        } catch (RuntimeException unavailable) {
            // Never propagate a cache or vendor network failure to playback or the main thread.
        }
        finally {
            syncing.set(false);
            runOnUiThread(() -> {
                lastRefreshMs=android.os.SystemClock.elapsedRealtime();
                tell("changed");
            });
        }
    }
    private void tell(String event) {
        if (ready && resumed && !closing && web!=null)
            web.evaluateJavascript("window.LiteFlixTVHome."+event+"()",null);
    }

    private boolean startCheck() {
        if (closing || !resumed || !checking.compareAndSet(false,true)) return false;
        try {
            releaseWorker.execute(() -> {
                try { lastCheck=ReleaseCheck.query(BuildConfig.VERSION_CODE); }
                catch (RuntimeException e) { lastCheck="{\"state\":\"network\"}"; }
                finally {
                    checking.set(false);
                    runOnUiThread(() -> tell("settingsChanged"));
                }
            });
        } catch(java.util.concurrent.RejectedExecutionException shutdown) {
            checking.set(false);
            return false;
        }
        return true;
    }

    private boolean clearDiskCache() {
        if (closing || !resumed || !clearing.compareAndSet(false,true)) return false;
        try {
            worker.execute(() -> {
                try { lastClear=directory.evictDiskOnly()?"ok":"error"; }
                catch (RuntimeException e) { lastClear="error"; }
                finally {
                    clearing.set(false);
                    runOnUiThread(() -> tell("settingsChanged"));
                }
            });
        } catch(java.util.concurrent.RejectedExecutionException shutdown) {
            clearing.set(false);
            return false;
        }
        return true;
    }

    /** Arguments are validated here AND upon entering PlayerActivity. No URL parameter exists. */
    public final class Bridge {
        @JavascriptInterface public String bootstrap() {
            if (closing) return "{}";
            try {
                return directory.document(library.snapshot(),syncing.get());
            } catch (JSONException e) { return "{}"; }
        }
        @JavascriptInterface public String library() {
            if (closing) return "{}";
            try { return library.snapshot().toString(); }
            catch (JSONException e) { return "{}"; }
        }
        @JavascriptInterface public String episodes(String id) {
            return !closing && Policy.id(id) ? new JSONArray(directory.episodes(id)).toString() : "[]";
        }
        @androidx.media3.common.util.UnstableApi
        @JavascriptInterface public boolean play(String id,String episode) {
            if (!resumed || closing || !Policy.id(id) || !Policy.episode(episode)
                    || !directory.episodes(id).contains(episode)
                    || BundledSamples.resolve(id,episode).length==0 || !opening.compareAndSet(false,true)) return false;
            runOnUiThread(() -> {
                if (closing || !resumed) { opening.set(false); return; }
                try {
                    startActivity(new Intent(MainActivity.this,PlayerActivity.class)
                            .putExtra("id",id).putExtra("episode",episode));
                } catch (RuntimeException e) {
                    opening.set(false);
                    Toast.makeText(MainActivity.this,"播放器启动失败",Toast.LENGTH_SHORT).show();
                }
            });
            return true;
        }
        @JavascriptInterface public boolean toggleFavorite(String id) {
            return resumed && !closing && directory.contains(id) && library.toggle(id);
        }
        @JavascriptInterface public boolean forgetHistory(String id,String ep) {
            return resumed && !closing && library.forget(id,ep);
        }
        @JavascriptInterface public String settings() {
            if (closing) return "{}";
            try {
                return new JSONObject().put("defaults",PlaybackDefaults.read(MainActivity.this).json())
                        .put("cache",clearing.get()?"busy":lastClear)
                        .put("update",checking.get()?new JSONObject().put("state","checking"):new JSONObject(lastCheck))
                        .toString();
            } catch(JSONException bad) { return "{}"; }
        }
        @JavascriptInterface public boolean checkUpdate() { return startCheck(); }
        @JavascriptInterface public boolean clearCatalogCache() { return clearDiskCache(); }
        @JavascriptInterface public boolean cycleDefault(String name) {
            if(closing || !resumed || name==null || name.length()>7) return false;
            PlaybackDefaults next=PlaybackDefaults.read(MainActivity.this).changed(name);
            if(next==null)return false;
            next.write(MainActivity.this);
            return true;
        }
        @JavascriptInterface public boolean refresh() {
            return resumed && !closing && MainActivity.this.refresh(true);
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        String action=KeyMap.action(event.getKeyCode());
        if (action == null || !ready || closing || web==null) return super.dispatchKeyEvent(event);
        if (KeyMap.shouldSend(event.getAction(),event.getRepeatCount(),action)) {
            // action comes only from KeyMap's fixed strings; never concatenate external content.
            web.evaluateJavascript("window.LiteFlixTVHome.key('"+action+"')",answer -> {
                if ("back".equals(action) && "false".equals(answer) && resumed && !closing) finish();
            });
        }
        return true;
    }
    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        opening.set(false);
        if (web!=null) { web.onResume(); web.postDelayed(poll,60000); }
        tell("returned");
        if (ready && android.os.SystemClock.elapsedRealtime()-lastRefreshMs>=1800000) refresh(false);
    }
    @Override protected void onPause() {
        resumed=false;
        if(web!=null) { web.removeCallbacks(poll); web.onPause(); }
        super.onPause();
    }
    @Override protected void onDestroy() {
        closing=true;
        ready=false;
        worker.shutdownNow();
        releaseWorker.shutdownNow();
        if (web!=null) {
            web.removeJavascriptInterface("LiteFlixTV");
            web.stopLoading();
            web.destroy();
            web=null;
        }
        super.onDestroy();
    }
}
