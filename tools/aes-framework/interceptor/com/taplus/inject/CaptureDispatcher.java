package com.taplus.inject;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Owns the bounded export queue and the portal's pending-capture signals. */
final class CaptureDispatcher {
    private CaptureDispatcher() {}
    private static final String TAG = "TaplusPickedMedia";
    private static final String PORTAL = PickedMedia.PORTAL;
    private static final String PICK_ID = PickedMedia.EXTRA_PICK_ID;
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(0, 1, 15, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), (task, executor) -> {
                Runnable old = executor.getQueue().poll();
                if (old != null) ((Export) old).dropped();
                if (!executor.getQueue().offer(task)) ((Export) task).dropped();
            });

    static void submit(Context context, String pick, Runnable action) {
        WORKER.execute(new Export(context, pick, action));
    }

    private static final class Export implements Runnable {
        final Context context;
        final String pick;
        final Runnable action;

        Export(Context context, String pick, Runnable action) {
            this.context = context;
            this.pick = pick;
            this.action = action;
        }

        void dropped() {
            Log.w(TAG, "export queue full: selection dropped");
            finishCapturing(context, pick);
        }

        @Override public void run() {
            try {
                action.run();
            } catch (RuntimeException | LinkageError failure) {
                // Exceptions here cannot reach the try/catch around the original callback.
                Log.w(TAG, "media export failed", failure);
                finishCapturing(context, pick);
            }
        }
    }

    static void finishCapturing(Context ctx, String pick) {
        try {
            ctx.sendBroadcast(new Intent("com.taplus.enhance.MEDIA_CAPTURE_FINISHED").setPackage(PORTAL)
                    .putExtra(PICK_ID, pick));
        } catch (RuntimeException | LinkageError ignored) { }
    }

    static void notifyCapturing(Context ctx, String pick) {
        try {
            Intent intent = new Intent("com.taplus.enhance.MEDIA_CAPTURING").setPackage(PORTAL)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra(PICK_ID, pick);
            ctx.sendBroadcast(intent);
        } catch (RuntimeException | LinkageError ignored) {
            // The popup simply keeps its normal tabs when the hint cannot be delivered.
        }
    }
}
