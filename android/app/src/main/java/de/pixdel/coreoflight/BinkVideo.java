package de.pixdel.coreoflight;

import android.graphics.Bitmap;

/** A Bink video read frame by frame (libbinkvideo.so, src/android/bink_video.c: FFmpeg's Bink decoder). */
final class BinkVideo {
    static {
        System.loadLibrary("binkvideo");
    }

    private BinkVideo() {}

    /** 0 when the file can't be read or isn't a video this decoder plays. */
    static native long open(String path);

    /** width, height and the time per frame in microseconds into out[0..2]. */
    static native void info(long handle, int[] out);

    /** The next frame into the bitmap (ARGB_8888): 1, 0 at the end, -1 on an error. */
    static native int next(long handle, Bitmap bitmap);

    static native void close(long handle);
}
