package com.taplus.enhance.popup;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.ViewParent;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

/** Keep the touch target and video surface attached while the photograph is displayed. */
public final class LivePhotoPlayer extends TextureView implements TextureView.SurfaceTextureListener {
    public interface Listener {
        void onStopped();
        void onFrame();
        void onError(Exception error);
    }

    private final Uri uri;
    private final Listener listener;
    private final GestureDetector gestures;
    private Surface surface;
    private ExoPlayer player;
    private boolean pressed, held, closed;
    private int videoWidth, videoHeight;

    public LivePhotoPlayer(Context context, Uri uri, Listener listener) {
        super(context);
        this.uri = uri;
        this.listener = listener;
        setOpaque(false);
        setContentDescription("实况照片");
        setSurfaceTextureListener(this);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public void onLongPress(MotionEvent event) {
                if (!pressed || closed) return;
                held = true;
                startVideo();
            }
        }, new Handler(Looper.getMainLooper()));
        gestures.setIsLongpressEnabled(true);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (closed) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            stopVideo();
            pressed = true;
            ViewParent parent = getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
        }
        gestures.onTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN) {
            pressed = false;
            stopVideo();
            ViewParent parent = getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
        }
        return true;
    }

    private void startVideo() {
        if (!held || closed || surface == null || player != null) return;
        try {
            ExoPlayer next = new ExoPlayer.Builder(getContext()).build();
            player = next;
            next.setVideoSurface(surface);
            next.setRepeatMode(Player.REPEAT_MODE_ONE);
            next.addListener(new Player.Listener() {
                @Override public void onVideoSizeChanged(VideoSize size) {
                    if (next != player) return;
                    videoWidth = Math.round(size.width * size.pixelWidthHeightRatio);
                    videoHeight = size.height;
                    fitVideo();
                }
                @Override public void onRenderedFirstFrame() {
                    if (next == player && held) listener.onFrame();
                }
                @Override public void onPlayerError(PlaybackException error) {
                    if (next != player) return;
                    stopVideo();
                    listener.onError(error);
                }
            });
            next.setMediaItem(MediaItem.fromUri(uri));
            next.prepare();
            next.play();
        } catch (RuntimeException error) {
            stopVideo();
            listener.onError(error);
        }
    }

    private void stopVideo() {
        held = false;
        ExoPlayer previous = player;
        player = null;
        if (previous != null) previous.release();
        listener.onStopped();
    }

    private void fitVideo() {
        int width = getWidth(), height = getHeight();
        if (videoWidth <= 0 || videoHeight <= 0 || width <= 0 || height <= 0) return;
        float fit = Math.min((float) width / videoWidth, (float) height / videoHeight);
        Matrix transform = new Matrix();
        transform.setScale(videoWidth * fit / width, videoHeight * fit / height, width / 2f, height / 2f);
        setTransform(transform);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        fitVideo();
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        surface = new Surface(texture);
        startVideo();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) { fitVideo(); }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) { }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        stopVideo();
        if (surface != null) surface.release();
        surface = null;
        return true;
    }

    public void close() {
        closed = true;
        pressed = false;
        MotionEvent cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        try { gestures.onTouchEvent(cancel); } finally { cancel.recycle(); }
        stopVideo();
        if (surface != null) surface.release();
        surface = null;
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
    }
}
