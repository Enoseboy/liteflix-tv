package app.liteflix.tv.libraryqa;

public final class TvHomeQaKeysTest {
    static void expect(boolean value) {
        if (!value) throw new AssertionError("key contract");
    }
    public static void main(String[] ignored) {
        expect("up".equals(TvHomeQaKeys.action(19)));
        expect("down".equals(TvHomeQaKeys.action(20)));
        expect("left".equals(TvHomeQaKeys.action(21)));
        expect("right".equals(TvHomeQaKeys.action(22)));
        expect("activate".equals(TvHomeQaKeys.action(23)));
        expect("activate".equals(TvHomeQaKeys.action(66)));
        expect("activate".equals(TvHomeQaKeys.action(160)));
        expect(TvHomeQaKeys.action(4)==null);
        expect("media".equals(TvHomeQaKeys.action(85)));
        expect(!TvHomeQaKeys.shouldSend(0,1,"media"));
        expect(TvHomeQaKeys.shouldSend(0,0,"media"));
        expect(TvHomeQaKeys.shouldSend(0,0,"activate"));
        expect(!TvHomeQaKeys.shouldSend(0,1,"activate"));
        expect(!TvHomeQaKeys.shouldSend(1,0,"activate"));
        expect(TvHomeQaKeys.shouldSend(0,4,"right"));
        expect(!TvHomeQaKeys.shouldSend(0,0,null));
        System.out.println("Native key mapping: 16/16 assertions passed (host JVM)");
    }
}
