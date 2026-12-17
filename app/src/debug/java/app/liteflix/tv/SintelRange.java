package app.liteflix.tv;

import java.io.IOException;

/** Only the B22 publisher edition, not a catalogue source or a general HTTP client. */
final class SintelRange {
    static final String URL = "https://video.blender.org/object-storage/web_videos/"
            + "0eb052d0-fd51-43e6-aa33-ecdbf77a5d40-818.mp4";
    static final long SIZE = 239096915L;
    static final long DURATION_MS = 888093L;
    static final int WIDTH = 1920, HEIGHT = 818;
    final long first, last;

    private SintelRange(long first, long last) {
        this.first = first;
        this.last = last;
    }

    static SintelRange request(String uri, long position, long length) throws IOException {
        if (!URL.equals(uri) || position < 0 || position >= SIZE
                || length == 0 || length < -1) throw new IOException("B23_ROUTE_REJECTED");
        long count = length == -1 ? SIZE - position : Math.min(length, SIZE - position);
        return new SintelRange(position, position + count - 1L);
    }

    String header() { return "bytes=" + first + "-" + last; }
    long length() { return last - first + 1; }

    void requireResponse(int code, String type, String encoding, String range, String size)
            throws IOException {
        if (code != 206 || !"video/mp4".equalsIgnoreCase(type)
                || (encoding != null && !"identity".equalsIgnoreCase(encoding))
                || !("bytes " + first + "-" + last + "/" + SIZE).equals(range)
                || (size != null && !Long.toString(length()).equals(size))) {
            throw new IOException("B23_RANGE_REJECTED_" + code);
        }
    }

    static boolean sameEdition(long duration, int width, int height) {
        return duration >= DURATION_MS - 100 && duration <= DURATION_MS + 100
                && width == WIDTH && height == HEIGHT;
    }
}
