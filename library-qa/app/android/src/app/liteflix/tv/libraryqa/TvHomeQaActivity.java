package app.liteflix.tv.libraryqa;

import android.app.Activity;
import android.graphics.Color;
import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.JavascriptInterface;
import org.json.JSONObject;
import org.json.JSONArray;
import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** TV-only preview shell: no network permission or updater; fixed private library store only. */
public final class TvHomeQaActivity extends Activity {
    private static final String ENTRY = "file:///android_asset/index.html";
    private WebView web;

    /** Single fixed key. No paths, URL, arbitrary settings, or native actions. */
    public static final class LocalLibraryStore {
        private static final String KEY = "offline_tv_library_v1";
        private final SharedPreferences prefs;
        LocalLibraryStore(Context context) {
            prefs = context.getSharedPreferences("liteflix_tv_library", Context.MODE_PRIVATE);
        }
        @JavascriptInterface public String read() {
            return prefs.getString(KEY,null);
        }
        @JavascriptInterface public synchronized boolean write(String json) {
            if (json == null || json.length() > 512 * 1024) return false;
            try {
                JSONObject value = new JSONObject(json);
                JSONArray favorites = value.getJSONArray("favorites"), history = value.getJSONArray("history");
                if (value.length()!=4 || value.getInt("schema")!=1 || value.getLong("seq")<0 ||
                    favorites.length()>600 || history.length()>1500) return false;
                for (int i=0;i<favorites.length();i++){
                    JSONObject row=favorites.getJSONObject(i);
                    if (row.length()!=3||!validId(row.getString("itemId"))||
                        row.getLong("seq")<=0||row.getLong("updatedAt")<0) return false;
                }
                for (int i=0;i<history.length();i++){
                    JSONObject row=history.getJSONObject(i);
                    if (row.length()!=7||!validId(row.getString("itemId"))||!row.has("episodeId")||
                        (!row.isNull("episodeId")&&!validId(row.getString("episodeId")))||
                        !(row.get("completed") instanceof Boolean)||
                        row.getLong("updatedAt")<0||row.getLong("seq")<=0) return false;
                    double pos=row.getDouble("positionSeconds"), duration=row.getDouble("durationSeconds");
                    if (!(pos>0&&duration>=pos&&duration<=604800)) return false;
                }
                return prefs.edit().putString(KEY,json).commit();
            } catch (Exception invalid) { return false; }
        }
        private boolean validId(String id) { return id!=null && id.matches("[A-Za-z0-9][A-Za-z0-9:._-]{0,95}"); }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.rgb(13, 17, 25)));
        if (android.os.Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            getWindow().getInsetsController().hide(android.view.WindowInsets.Type.systemBars());
            getWindow().getInsetsController().setSystemBarsBehavior(
                android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(5894);
        }
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(13,17,25));
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        WebView.setWebContentsDebuggingEnabled(false);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setBlockNetworkLoads(true);
        settings.setDomStorageEnabled(false);
        web.addJavascriptInterface(new LocalLibraryStore(this), "LiteFlixTvPrivateStore");
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        // A native TV key is forwarded as script and is not a WebView activation token.
        // The offline page starts its single fixed local clip only from an explicit OK/click.
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !ENTRY.equals(r.getUrl().toString());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return !ENTRY.equals(url);
            }
        });
        setContentView(web);
        web.requestFocus();
        web.loadUrl(ENTRY);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        final String action = TvHomeQaKeys.action(e.getKeyCode());
        if (web == null || action == null) return super.dispatchKeyEvent(e);
        if (android.os.Build.VERSION.SDK_INT >= 30 && web.getRootWindowInsets() != null &&
            web.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime()))
            return super.dispatchKeyEvent(e);
        if (TvHomeQaKeys.shouldSend(e.getAction(),e.getRepeatCount(),action)) {
            // action comes exclusively from the fixed mapping, never from the catalogue.
            web.evaluateJavascript("window.LiteFlixTVHome && LiteFlixTVHome.key('" + action + "')", null);
        }
        return true;
    }

    @Override public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("(function(){try{return !!(window.LiteFlixTVHome && LiteFlixTVHome.key('back'))}catch(e){return false}})()", handled -> {
            if (!"true".equals(handled)) TvHomeQaActivity.super.onBackPressed();
        });
    }

    @Override protected void onPause() {
        if (web != null) {
            web.evaluateJavascript("window.LiteFlixTVHome && LiteFlixTVHome.suspend()",null);
            web.onPause();
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override protected void onDestroy() {
        if (web != null) { web.removeJavascriptInterface("LiteFlixTvPrivateStore"); web.destroy(); web=null; }
        super.onDestroy();
    }
}
