package app.liteflix.tv.data;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/** An isolated app-private cache, never a live server. Fail on the first attempted download. */
public final class RecoveryCacheFixture {
    private static final long WHEN=1700000000000L;
    private static final String CATALOG="""
        {"version":"2026.12.16.0631","updated":"2026-12-16","source":"synthetic",
         "items":{"movie:7":["movie",7,"本机电影","2026-02-21","",0,"","","",""],
                  "tv:7":["tv",7,"本机剧集","2026-01-31","",0,"","","CN","2"]},
         "rails":[{"id":"week-cn","title":"本周","ids":["tv:7","movie:7"]}],
         "rankings":[{"id":"rank-one","title":"第一","ids":["movie:7"]}],
         "calendar":["movie:7","tv:7"]}
        """;
    private static final String LIVE="""
        {"version":"2026.12.13-2","channels":[
          {"name":"本机频道","group":"频道组","url":"https://stream.example/a.m3u8"},
          {"name":"页面频道","group":"频道组","page":"https://www.example/program"}],
         "checked":"2026-12-16 08:54 UTC","fail":{}}
        """;
    public static CatalogRepository open(File dir,boolean populate,AtomicInteger attempts) throws Exception {
        if(populate) {
            CatalogStore store=new CatalogStore(dir);
            store.write(CatalogRepository.Document.CATALOG,WHEN,CATALOG.getBytes(StandardCharsets.UTF_8));
            store.write(CatalogRepository.Document.LIVE,WHEN-86400000L,LIVE.getBytes(StandardCharsets.UTF_8));
        }
        return new CatalogRepository(dir,doc->{
            attempts.incrementAndGet();
            throw new AssertionError("recovery must not fetch");
        },()->WHEN+7L*86400000L);
    }
}
