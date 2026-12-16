package app.liteflix.tv;

import android.view.KeyEvent;

/** Unreachable in release: only the debug factory can create this session. */
interface LocalSignalSession {
    void start();
    void pause();
    void stop();
    boolean key(KeyEvent e);
}
