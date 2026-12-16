package app.liteflix.tv;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.json.JSONObject;

/**
 * Host-only, read-only replay. Pass a local URL-redacted compact snapshot.
 * Does not emit names, IDs, URLs, timestamps, or account information.
 */
public final class RecoveryShelfProbe {
    public static void main(String[] args) throws Exception {
        if(args.length!=1)throw new IllegalArgumentException("one compact snapshot path");
        byte[] input=Files.readAllBytes(Path.of(args[0]));
        if(input.length>16*1024*1024)throw new IllegalArgumentException("oversized input");
        JSONObject source=new JSONObject(new String(input,StandardCharsets.UTF_8));
        if(source.opt("library")!=null)throw new IllegalArgumentException("catalog only");
        RecoveryShelf shelf=RecoveryShelf.read(source,new JSONObject());
        RecoveryShelf.Cursor focus=new RecoveryShelf.Cursor(shelf);
        JSONObject out=new JSONObject();
        int visited=0,cards=0,pages=0;
        for(RecoveryShelf.Tab tab:RecoveryShelf.Tab.values()) {
            if(focus.tab()!=tab||focus.list())throw new IllegalStateException("tab");
            List<RecoveryShelf.Row> list=shelf.rows(tab);
            out.put(tab.name(),list.size());
            if(list.size()>0) {
                focus.input("down");
                for(int i=0;i<list.size();i++) {
                    if(!focus.list()||focus.detail()||focus.index()!=i
                            ||focus.first()!=i-i%RecoveryShelf.PAGE)throw new IllegalStateException("wrong cursor");
                    if(i%RecoveryShelf.PAGE==0)pages++;
                    if(!focus.input("activate")||!focus.detail()||!focus.input("back")
                            ||focus.detail()||!focus.list()||focus.index()!=i)
                        throw new IllegalStateException("wrong detail/back");
                    cards++;
                    focus.input("down");
                }
                if(!focus.input("back")||focus.list()||focus.index()!=list.size()-1)
                    throw new IllegalStateException("wrong tab/back");
            }
            visited+=list.size();focus.input("right");
        }
        if(focus.input("back"))throw new IllegalStateException("wrong exit");
        out.put("inputSha256",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input)))
           .put("schema",1).put("inputRows",source.getJSONArray("items").length())
           .put("visibleRows",visited).put("pages",pages).put("detailBackPairs",cards)
           .put("hostModelOnly",true).put("androidDisplayTest",false);
        System.out.println(out);
    }
}
