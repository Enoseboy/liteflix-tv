package app.liteflix.tv;

import org.json.JSONObject;
import java.util.Collections;
import java.util.List;

/** Production builds have no debug media, stubs or fixture authorizations. */
final class BundledSamples {
    static String artworkAsset(String method,String url,boolean top){return null;}
    @androidx.media3.common.util.UnstableApi
    static androidx.media3.datasource.DataSource.Factory guard(LocalRoute route,
            androidx.media3.datasource.DataSource.Factory assetOnly) {
        return assetOnly;
    }
    static String mediaUri(LocalRoute route){return "asset:///"+route.path;}
    static boolean lab(String id,String episode){return false;}
    static LocalSignalSession openLab(android.app.Activity owner){throw new IllegalStateException();}
    static RecoveryMenu.Sample[] recovery() { return new RecoveryMenu.Sample[0]; }
    static List<String> episodes(String id) { return Collections.emptyList(); }
    static LocalRoute[] resolve(String id, String episode) { return new LocalRoute[0]; }
    static void augment(JSONObject doc) {}
}
