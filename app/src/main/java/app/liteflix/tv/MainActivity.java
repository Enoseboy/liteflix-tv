package app.liteflix.tv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import app.liteflix.tv.data.ReleaseCheck;
import org.json.JSONObject;
import org.json.JSONArray;
import org.json.JSONException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import app.liteflix.tv.data.CatalogRepository;
import app.liteflix.tv.data.LiveResolver;
import app.liteflix.tv.data.PlaybackPlan;
import app.liteflix.tv.data.PlaybackResolver;
import app.liteflix.tv.data.SourceHealth;

/** A single trusted packaged HTTPS origin; no proxy, no disk URL and no external Intent routing. */
public final class MainActivity extends Activity {
    private volatile WebView web;
    private volatile RecoveryScreen recovery;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable startupTimeout=() -> {
        if (!this.closing && !this.ready && this.web!=null) failurePage(R.string.recovery_timeout,false);
    };
    private Directory directory;
    private Library library;
    private final SourceHealth sourceHealth = new SourceHealth();
    private final AtomicBoolean opening=new AtomicBoolean();
    private final AtomicBoolean syncing=new AtomicBoolean();
    private final AtomicBoolean checking=new AtomicBoolean();
    private final AtomicBoolean clearing=new AtomicBoolean();
    private final AtomicBoolean resolving=new AtomicBoolean();
    private volatile String lastCheck="{\"state\":\"idle\"}";
    private volatile String lastClear="idle";
    private final ExecutorService releaseWorker=Executors.newSingleThreadExecutor();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ExecutorService playbackWorker=Executors.newSingleThreadExecutor();
    private volatile boolean resumed, closing;
    private boolean ready;
    private long lastRefreshMs;
    private boolean cacheOpened;
    private static final long REFRESH_MS=1800000L, RETRY_MS=60000L;
    private boolean refreshDue() {
        long elapsed=android.os.SystemClock.elapsedRealtime()-lastRefreshMs;
        return elapsed>=(directory.needsRetry()?RETRY_MS:REFRESH_MS);
    }
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (closing || !resumed || web==null) return;
            if (refreshDue()) refresh(false);
            web.postDelayed(this,60000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        directory = new Directory(getApplicationContext());
        library = new Library(this);
        tryHome();
    }

    private static void trace(String event) {
        if (BuildConfig.DEBUG) android.util.Log.i("LiteFlixTV",event);
    }

    private void tryHome() {
        if(closing || isFinishing())return;
        recovery=null;
        try { openHome(); }
        catch (RuntimeException | LinkageError unavailable) {
            failurePage(R.string.webview_unavailable,false);
        }
    }
    private void dropHome(boolean rendererGone) {
        main.removeCallbacks(startupTimeout);
        ready=false;
        WebView old=web;
        web=null; // stale asynchronous callbacks and bridges may not operate on a replacement
        if(old==null)return;
        old.removeCallbacks(poll);
        android.view.ViewParent owner=old.getParent();
        if(owner instanceof android.view.ViewGroup)((android.view.ViewGroup)owner).removeView(old);
        if(!rendererGone) {
            try {
                old.removeJavascriptInterface("LiteFlixTV");
                old.stopLoading();
            } catch(RuntimeException discarded) { /* a dead implementation may refuse cleanup */ }
        }
        try { old.destroy(); } catch(RuntimeException discarded) { /* never reuse this WebView */ }
    }
    private void failurePage(int reason,boolean rendererGone) {
        dropHome(rendererGone);
        if(closing || isFinishing())return;
        trace(rendererGone?"recovery-renderer":reason==R.string.recovery_timeout?"recovery-timeout":"recovery-webview");
        recovery=new RecoveryScreen(this,reason,BundledSamples.recovery(),new RecoveryScreen.Action(){
            @Override public void inspect(RecoveryScreen owner,RecoveryPanel target) {
                if(!resumed||closing||owner!=recovery||!owner.accepts(target))return;
                try {
                    worker.execute(() -> {
                        if(closing||recovery!=owner||!owner.accepts(target))return;
                        RecoveryShelf state;
                        try { state=directory.inspectCache(library.snapshot()); }
                        catch(RuntimeException|JSONException unreadable){ state=RecoveryShelf.unavailable(); }
                        final RecoveryShelf result=state;
                        runOnUiThread(() -> {
                            if(!closing&&!isFinishing()&&recovery==owner)owner.present(target,result);
                        });
                    });
                } catch(java.util.concurrent.RejectedExecutionException stopped) {
                    if(!closing&&recovery==owner)owner.present(target,RecoveryShelf.unavailable());
                }
            }
            @Override public void retry(){ if(resumed && !closing)tryHome(); }
            @androidx.media3.common.util.UnstableApi
            @Override public void sample(RecoveryMenu.Sample entry) {
                if(!requestPlay(null,entry.id,entry.episode))
                    Toast.makeText(MainActivity.this,"本地样片暂不可用",Toast.LENGTH_SHORT).show();
            }
        });
        recovery.show();
    }

    @SuppressWarnings("deprecation")
    private class LocalClient extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        @Override public boolean shouldOverrideUrlLoading(WebView v,String url) { return true; }

        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            String leaf=Policy.asset(r.getMethod(), r.getUrl().toString(), r.isForMainFrame());
            if (BuildConfig.DEBUG && leaf==null) {
                String image=BundledSamples.artworkAsset(r.getMethod(),r.getUrl().toString(),r.isForMainFrame());
                if(image!=null) {
                    try {
                        return new WebResourceResponse("image/webp",null,200,"OK",
                                Collections.singletonMap("X-Content-Type-Options","nosniff"),getAssets().open(image));
                    } catch(IOException ignored) { /* keep the upright fallback, never navigate */ }
                }
            }
            if (leaf != null) {
                try {
                    String type=leaf.endsWith(".css")?"text/css":
                            leaf.endsWith(".js")?"application/javascript":leaf.endsWith(".jpg")?"image/jpeg":"text/html";
                    return new WebResourceResponse(type,leaf.endsWith(".jpg")?null:"UTF-8",200,"OK",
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
                main.removeCallbacks(startupTimeout);
                ready="true".equals(value);
                if (!ready) { failurePage(R.string.webview_unavailable,false); return; }
                trace("home-ready");
                v.requestFocus();
                refresh(false);
            });
        }
    }
    @androidx.annotation.RequiresApi(26)
    private final class ModernClient extends LocalClient {
        @Override public boolean onRenderProcessGone(WebView v,android.webkit.RenderProcessGoneDetail detail) {
            if(web==v)failurePage(R.string.recovery_renderer,true);
            return true;
        }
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
        web.setWebViewClient(android.os.Build.VERSION.SDK_INT>=26?new ModernClient():new LocalClient());
        web.addJavascriptInterface(new Bridge(web),"LiteFlixTV");
        setContentView(web);
        main.postDelayed(startupTimeout,30000);
        web.loadUrl(Policy.START);
        if(resumed)web.postDelayed(poll,60000);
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

    @androidx.media3.common.util.UnstableApi
    private boolean requestPlay(WebView owner,String id,String episode) {
        if (!resumed || closing || owner!=web || !Policy.id(id) || !Policy.episode(episode)
                || (!BundledSamples.lab(id,episode) && (!directory.episodes(id).contains(episode)
                    || BundledSamples.resolve(id,episode).length==0))
                || !opening.compareAndSet(false,true)) return false;
        // Never start the player inside a D-pad key-up dispatch; let the UI
        // acknowledge the outgoing key before asking Android to transfer focus.
        main.post(() -> {
            if (closing || !resumed || owner!=web) { opening.set(false); return; }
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

    private void tellPlayback(WebView owner, JSONObject payload) {
        if (owner == null || payload == null) return;
        final String script = "window.LiteFlixTVHome&&LiteFlixTVHome.onPlayback(" + JSONObject.quote(payload.toString()) + ")";
        main.post(() -> {
            if (!closing && resumed && ready && web == owner && web != null)
                web.evaluateJavascript(script, null);
        });
    }

    private void resolvePlaybackTask(WebView owner, String requestId, String itemId, String episodeId) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("requestId", requestId).put("itemId", itemId).put("episodeId", episodeId);
            CatalogRepository.Snapshot snapshot = null;
            try { snapshot = directory.playbackSnapshot(); } catch (RuntimeException unavailable) { }
            List<PlaybackRoute> routes = Collections.emptyList();
            PlaybackPlan plan = null;
            if (snapshot != null && !snapshot.sites().isEmpty()) {
                try (PlaybackResolver resolver = new PlaybackResolver(snapshot, sourceHealth)) {
                    plan = resolver.plan(itemId, episodeId, 9000);
                    routes = plan.routes(episodeId);
                }
            }
            if (routes.isEmpty()) {
                payload.put("state", "empty");
            } else {
                PlaybackSessionStore.Session session = PlaybackSessionStore.SHARED.register(plan);
                payload.put("state", "ready").put("token", session.token)
                        .put("episodeCount", session.episodeIds.size());
                JSONArray rows = new JSONArray();
                for (int i = 0; i < session.routes.size(); i++) {
                    PlaybackRoute route = session.routes.get(i);
                    rows.put(new JSONObject().put("index", i).put("line", route.line)
                            .put("label", route.label).put("siteName", route.siteName)
                            .put("format", route.format));
                }
                payload.put("routes", rows);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            payload = new JSONObject();
            try { payload.put("requestId", requestId).put("state", "cancelled"); } catch (JSONException ignored) { }
        } catch (RuntimeException | JSONException failed) {
            payload = new JSONObject();
            try { payload.put("requestId", requestId).put("state", "error"); } catch (JSONException ignored) { }
        } finally {
            resolving.set(false);
            tellPlayback(owner, payload);
        }
    }

    @androidx.media3.common.util.UnstableApi
    private boolean startResolvedPlayback(PlaybackSessionStore.Session session, int index, boolean live) {
        if (session == null || index < 0 || index >= session.routes.size()) return false;
        return startNetworkPlayer(session.token, index, live);
    }

    @androidx.media3.common.util.UnstableApi
    private boolean startLivePlayback(PlaybackSessionStore.LiveSession session) {
        if (session == null || session.selected < 0 || session.selected >= session.channels.size()) return false;
        return startNetworkPlayer(session.token, session.selected, true);
    }

    @androidx.media3.common.util.UnstableApi
    private boolean startNetworkPlayer(String token, int index, boolean live) {
        if (!resumed || closing || token == null || !opening.compareAndSet(false, true)) return false;
        boolean queued = main.post(() -> {
            if (closing || !resumed || isFinishing()) { opening.set(false); return; }
            try {
                startActivity(new Intent(MainActivity.this, NetworkPlayerActivity.class)
                        .putExtra("sessionToken", token)
                        .putExtra("routeIndex", index)
                        .putExtra("live", live));
            } catch (RuntimeException failed) {
                opening.set(false);
                Toast.makeText(MainActivity.this, "播放器启动失败", Toast.LENGTH_SHORT).show();
            }
        });
        if (!queued) opening.set(false);
        return queued;
    }

    private boolean requestOfficialPage(WebView owner,String id) {
        if (!resumed || closing || owner==null || owner!=web || directory.officialPage(id)==null
                || !opening.compareAndSet(false,true))return false;
        boolean queued=main.post(() -> {
            if (closing || !resumed || owner!=web) { opening.set(false); return; }
            if (!OfficialPageActivity.launch(this,directory,id)) {
                opening.set(false);
                Toast.makeText(this,"官网入口已变化或暂不可用，请稍后重试",Toast.LENGTH_SHORT).show();
            }
        });
        if(!queued)opening.set(false);
        return queued;
    }

    /** Arguments are validated here AND upon entering protected activities. No URL parameter exists. */
    public final class Bridge {
        private final WebView owner;
        Bridge(WebView origin){owner=origin;}
        private boolean inactive(){return closing || web!=owner;}
        @JavascriptInterface public String bootstrap() {
            if (inactive()) return "{}";
            try {
                return directory.document(library.snapshot(),syncing.get());
            } catch (JSONException e) { return "{}"; }
        }
        @JavascriptInterface public String library() {
            if (inactive()) return "{}";
            try { return library.snapshot().toString(); }
            catch (JSONException e) { return "{}"; }
        }
        @JavascriptInterface public String episodes(String id) {
            return !inactive() && Policy.id(id) ? new JSONArray(directory.episodes(id)).toString() : "[]";
        }
        @androidx.media3.common.util.UnstableApi
        @JavascriptInterface public boolean play(String id,String episode) {
            return !inactive() && requestPlay(owner,id,episode);
        }
        @JavascriptInterface public boolean resolvePlayback(String itemId,String episodeId,String requestId) {
            if (inactive() || !resumed || !Policy.id(itemId) || !Policy.episode(episodeId)
                    || requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,48}")
                    || !resolving.compareAndSet(false, true)) return false;
            final WebView origin = owner;
            try {
                playbackWorker.execute(() -> resolvePlaybackTask(origin, requestId, itemId, episodeId));
            } catch (java.util.concurrent.RejectedExecutionException stopped) {
                resolving.set(false);
                return false;
            }
            return true;
        }
        @androidx.media3.common.util.UnstableApi
        @JavascriptInterface public boolean playRoute(String token,int index) {
            if (inactive() || !resumed) return false;
            final PlaybackSessionStore.Session session = PlaybackSessionStore.SHARED.get(token);
            if (session == null || index < 0 || index >= session.routes.size()) return false;
            return startResolvedPlayback(session, index, session.itemId.startsWith("live:"));
        }
        @androidx.media3.common.util.UnstableApi
        @JavascriptInterface public boolean playLive(String channelId) {
            if (inactive() || !resumed || channelId == null || !channelId.startsWith("live:")
                    || !Policy.id(channelId)) return false;
            CatalogRepository.Snapshot snapshot;
            try { snapshot = directory.playbackSnapshot(); } catch (RuntimeException unavailable) { return false; }
            if (snapshot == null) return false;
            LiveResolver resolver = new LiveResolver(snapshot);
            List<PlaybackRoute> all = resolver.all();
            int selected = -1;
            for (int i = 0; i < all.size(); i++) {
                if (channelId.equals(all.get(i).itemId)) { selected = i; break; }
            }
            if (selected < 0) {
                List<PlaybackRoute> single = resolver.resolve(channelId);
                if (single.isEmpty()) return false;
                all = single;
                selected = 0;
            }
            final PlaybackSessionStore.LiveSession session = PlaybackSessionStore.SHARED.registerLive(all, selected);
            return startLivePlayback(session);
        }
        @JavascriptInterface public boolean openOfficialPage(String id) {
            return !inactive() && requestOfficialPage(owner,id);
        }
        @JavascriptInterface public boolean toggleFavorite(String id) {
            return resumed && !inactive() && directory.contains(id) && library.toggle(id);
        }
        @androidx.media3.common.util.UnstableApi
        @JavascriptInterface public boolean playEvidenceDebug(String id) {
            if (!BuildConfig.DEBUG || inactive() || !resumed || !Policy.id(id)) return false;
            List<PlaybackRoute> routes=directory.evidenceDebugRoutes(id);
            if(routes.isEmpty())return false;
            PlaybackSessionStore.Session session=PlaybackSessionStore.SHARED.register("qa:"+id,"s1:e1",routes);
            return startResolvedPlayback(session,0,false);
        }
        @JavascriptInterface public boolean toggleWish(String id) {
            return resumed && !inactive() && directory.contains(id) && library.toggleWish(id);
        }
        @JavascriptInterface public boolean forgetHistory(String id,String ep) {
            return resumed && !inactive() && library.forget(id,ep);
        }
        @JavascriptInterface public String settings() {
            if (inactive()) return "{}";
            try {
                return new JSONObject().put("defaults",PlaybackDefaults.read(MainActivity.this).json())
                        .put("cache",clearing.get()?"busy":lastClear)
                        .put("update",checking.get()?new JSONObject().put("state","checking"):new JSONObject(lastCheck))
                        .toString();
            } catch(JSONException bad) { return "{}"; }
        }
        @JavascriptInterface public String sourceHealth() {
            if (inactive()) return "[]";
            try {
                JSONArray rows = new JSONArray();
                for (SourceHealth.Status status : MainActivity.this.sourceHealth.statuses(System.currentTimeMillis())) {
                    rows.put(new JSONObject().put("siteId", status.siteId)
                            .put("failStreak", status.failStreak)
                            .put("disableCount", status.disableCount)
                            .put("permanent", status.permanent)
                            .put("disabledUntil", status.disabledUntil));
                }
                return rows.toString();
            } catch (JSONException bad) { return "[]"; }
        }
        @JavascriptInterface public boolean checkUpdate() { return !inactive() && startCheck(); }
        @JavascriptInterface public boolean clearCatalogCache() { return !inactive() && clearDiskCache(); }
        @JavascriptInterface public boolean cycleDefault(String name) {
            if(inactive() || !resumed || name==null || name.length()>7) return false;
            PlaybackDefaults next=PlaybackDefaults.read(MainActivity.this).changed(name);
            if(next==null)return false;
            next.write(MainActivity.this);
            return true;
        }
        @JavascriptInterface public boolean refresh() {
            return resumed && !inactive() && MainActivity.this.refresh(true);
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        String action=KeyMap.action(event.getKeyCode());
        if(recovery!=null && resumed && !closing && recovery.dispatch(event,action))return true;
        if (action == null || !ready || closing || web==null) return super.dispatchKeyEvent(event);
        if (KeyMap.shouldSend(event.getAction(),event.getRepeatCount(),action)) {
            // action comes only from KeyMap's fixed strings; never concatenate external content.
            WebView origin=web;
            origin.evaluateJavascript("window.LiteFlixTVHome.key('"+action+"')",answer -> {
                if(origin!=web)return;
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
        if (ready && refreshDue()) refresh(false);
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(!focused && recovery!=null)recovery.cancelPress();
    }
    @Override protected void onPause() {
        resumed=false;
        if(recovery!=null)recovery.cancelPress();
        if(web!=null) { web.removeCallbacks(poll); web.onPause(); }
        super.onPause();
    }
    @Override protected void onDestroy() {
        closing=true;
        ready=false;
        worker.shutdownNow();
        releaseWorker.shutdownNow();
        playbackWorker.shutdownNow();
        PlaybackSessionStore.SHARED.clear();
        recovery=null;
        dropHome(false);
        super.onDestroy();
    }
}
