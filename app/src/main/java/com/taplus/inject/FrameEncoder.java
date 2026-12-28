package com.taplus.inject;

import android.graphics.Bitmap;
import java.io.IOException;
import java.io.OutputStream;

/** Full-canvas GIF frames; finish() writes the stream trailer. */
public interface FrameEncoder {
    void add(Bitmap bitmap, int delayMs) throws IOException;
    void finish() throws IOException;

    static FrameEncoder create(OutputStream out, int width, int height) throws IOException {
        return new AnimatedGif(out, width, height);
    }
}
