package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;

public final class RecoveryMenuTest {
    @Test public void productionStyleHasNoImplicitSample() {
        RecoveryMenu m=new RecoveryMenu(new RecoveryMenu.Sample[0]);
        assertEquals(3,m.size()); assertEquals(RecoveryMenu.Kind.RETRY,m.kind(0));
        assertEquals(RecoveryMenu.Kind.CACHE,m.kind(1)); assertEquals(RecoveryMenu.Kind.EXIT,m.kind(2)); assertNull(m.sample(0));
        assertFalse(m.move("up")); assertTrue(m.move("down")); assertTrue(m.move("down")); assertFalse(m.move("down"));
        assertEquals(RecoveryMenu.Kind.EXIT,m.kind(m.selection()));
    }
    @Test public void debugLabelsMatchResolvableBundledEpisodes() {
        RecoveryMenu m=new RecoveryMenu(BundledSamples.recovery());
        assertEquals(5,m.size()); assertEquals("s1:e2",m.sample(0).episode);
        assertEquals("s1:e1",m.sample(1).episode);
        for(int i=0;i<2;i++) {
            RecoveryMenu.Sample s=m.sample(i);
            assertEquals(RecoveryMenu.Kind.SAMPLE,m.kind(i));
            LocalRoute[] routes=BundledSamples.resolve(s.id,s.episode);
            assertTrue(routes.length>0); assertTrue(s.label.endsWith(routes[0].label));
            assertNotEquals(BundledSamples.STUB,s.id);
        }
        assertNull(m.sample(2)); assertEquals(RecoveryMenu.Kind.RETRY,m.kind(2));
    }
    @Test public void directionalFocusDoesNotWrapOrAdvanceOnActivation() {
        RecoveryMenu m=new RecoveryMenu(BundledSamples.recovery());
        assertFalse(m.move("up")); assertFalse(m.move("activate")); assertFalse(m.move("right"));
        assertEquals(0,m.selection()); for(int i=0;i<4;i++)assertTrue(m.move("down"));
        assertFalse(m.move("down")); assertEquals(4,m.selection()); assertTrue(m.move("up"));
        assertEquals(RecoveryMenu.Kind.CACHE,m.kind(m.selection())); assertTrue(m.move("up"));
        assertEquals(RecoveryMenu.Kind.RETRY,m.kind(m.selection()));
        assertFalse(KeyMap.shouldSend(0,1,"activate")); assertFalse(KeyMap.shouldSend(1,0,"activate"));
    }
    @Test public void opensOnlyAfterMatchingReleaseNeverOnHoldOrCancelledKey() {
        RecoveryMenu m=new RecoveryMenu(BundledSamples.recovery());
        assertFalse(m.confirm(1,0,23,false));
        assertFalse(m.confirm(0,0,23,false)); assertFalse(m.confirm(0,1,23,false));
        assertTrue(m.confirm(1,0,23,false)); assertFalse(m.confirm(1,0,23,false));
        assertFalse(m.confirm(0,0,66,false)); assertFalse(m.confirm(1,0,23,false));
        m.confirm(0,0,23,false);m.cancel();assertFalse(m.confirm(1,0,23,false));
        m.confirm(0,0,23,false);m.move("down");assertFalse(m.confirm(1,0,23,false));
        m.confirm(0,0,23,false);assertFalse(m.confirm(1,0,23,true));
    }
    @Test public void watchdogNeverRelaxesWithoutDebugExplicitOptInAndExactTestModel() {
        assertEquals(18000,StartPolicy.timeoutMs(false,true,"generic_x86","AOSP TV on x86"));
        assertEquals(18000,StartPolicy.timeoutMs(false,false,"generic_x86","AOSP TV on x86"));
        assertEquals(18000,StartPolicy.timeoutMs(true,false,"generic_x86","AOSP TV on x86"));
        assertEquals(18000,StartPolicy.timeoutMs(true,true,"generic_x86","TV"));
        assertEquals(18000,StartPolicy.timeoutMs(true,true,null,null));
        assertEquals(120000,StartPolicy.timeoutMs(true,true,"generic_x86","AOSP TV on x86"));
    }
    @Test public void menusAreImmutableAndIgnoreExternalMedia() {
        RecoveryMenu.Sample[] a=BundledSamples.recovery();
        RecoveryMenu m=new RecoveryMenu(a);a[0]=null;assertNotNull(m.sample(0));
        assertThrows(IllegalArgumentException.class,()->new RecoveryMenu.Sample("https://demo.invalid","s1:e2","x"));
        assertThrows(IllegalArgumentException.class,()->new RecoveryMenu.Sample(BundledSamples.ID,"../../file","x"));
        assertThrows(IllegalArgumentException.class,()->new RecoveryMenu.Sample(BundledSamples.ID,"s1:e1",""));
        assertThrows(IllegalArgumentException.class,()->new RecoveryMenu(a));
        assertThrows(IndexOutOfBoundsException.class,()->m.kind(-1));
    }
}
