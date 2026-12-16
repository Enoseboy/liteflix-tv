package app.liteflix.tv;

/** Emulated x86 TV without hardware acceleration can take tens of seconds just to verify Media3.
 * Dev-only diagnostic tolerance never changes the frame / motion proof or a release deadline.
 */
final class StartPolicy {
    private StartPolicy(){}
    static long timeoutMs(boolean debug,boolean explicit,String device,String model) {
        return debug && explicit && "generic_x86".equals(device) && "AOSP TV on x86".equals(model)
                ?120000L:18000L;
    }
}
