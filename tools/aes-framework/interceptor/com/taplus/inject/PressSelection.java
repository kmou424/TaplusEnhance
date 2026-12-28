package com.taplus.inject;

import android.content.Context;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.VideoView;

/** Gesture state only. Never retain a host View or the recycled MotionEvent. */
final class PressSelection {
    private PressSelection() {}
    private static final String TAG = "TaplusPickedMedia";
    private static long downTime = -1;
    private static long lastEvent;
    private static float rawX, rawY;
    private static boolean active;
    private static volatile Hit hit;

    private static final class Hit {
        final float x, y;
        final long at;
        Hit(PointF point, long time) { x = point.x; y = point.y; at = time; }
    }

    static void touch(MotionEvent event) {
        if (event == null) return;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            active = false;
            if (action == MotionEvent.ACTION_CANCEL) hit = null;
            return;
        }
        if (event.getPointerCount() == 0) return;
        // A lazily created interceptor may see POINTER_DOWN without the preceding DOWN.
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            hit = null;
            downTime = event.getDownTime();
            active = true;
        }
        if (!active || event.getDownTime() != downTime) return;
        rawX = event.getRawX();
        rawY = event.getRawY();
        lastEvent = event.getEventTime();
    }

    private static int mode(Context context) {
        return context == null ? 1 : android.provider.Settings.System.getInt(
                context.getContentResolver(), "support_long_press_mode", 1);
    }

    static boolean enabled(Context context) {
        try { return mode(context) != 0; }
        catch (RuntimeException | LinkageError failure) {
            Log.w(TAG, "native hold setting unavailable", failure);
            return true; // Defer to the stock detector.
        }
    }

    private static boolean valid(PointF p) {
        return p != null && Float.isFinite(p.x) && Float.isFinite(p.y) && (p.x != 0f || p.y != 0f);
    }

    static PointF select(PointF first, PointF second, View root) {
        hit = null;
        PointF selected = valid(first) ? first : valid(second) ? second : null;
        if (selected == first && first != null && valid(second) && root != null) {
            try {
                if (mode(root.getContext()) == 2 && touchContentScore(root, second, new int[] {256}, 0)
                        > touchContentScore(root, first, new int[] {256}, 0)) selected = second;
            } catch (RuntimeException | LinkageError failure) {
                Log.w(TAG, "view scoring failed; keeping native point", failure);
            }
        }
        long now = SystemClock.uptimeMillis();
        if (selected == null && active && now >= lastEvent && now - lastEvent <= 10000) {
            PointF raw = new PointF(rawX, rawY);
            if (valid(raw)) selected = raw;
        }
        // Some clients signal longPress before selection, others after. Commit one snapshot
        // at the actual selection, without relying on the ordering of those callbacks.
        if (selected != null) hit = new Hit(selected, now);
        return selected;
    }

    static PointF current() {
        Hit selected = hit;
        if (selected == null) return null;
        long age = SystemClock.uptimeMillis() - selected.at;
        return age >= 0 && age <= 1500 ? new PointF(selected.x, selected.y) : null;
    }

    private static int touchContentScore(View view, PointF point, int[] budget, int depth) {
        if (view == null || budget[0]-- <= 0 || depth > 64 || view.getVisibility() != View.VISIBLE
                || view.getAlpha() == 0f) return 0;
        Rect bounds = new Rect();
        if (!view.getGlobalVisibleRect(bounds) || !bounds.contains((int) point.x, (int) point.y)) return 0;
        int score = 0;
        if (view instanceof ImageView && ((ImageView) view).getDrawable() != null
                && !(((ImageView) view).getDrawable() instanceof ColorDrawable)
                && !"com.tencent.mm.ui.chatting.ChattingImageBGView".equals(view.getClass().getName())) score = 3;
        else if (view instanceof VideoView || view instanceof android.view.TextureView) score = 3;
        else if (view instanceof android.widget.TextView
                && !android.text.TextUtils.isEmpty(((android.widget.TextView) view).getText())) score = 2;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = group.getChildCount() - 1; index >= 0 && budget[0] > 0; index--) {
                score = Math.max(score, touchContentScore(group.getChildAt(index), point, budget, depth + 1));
                if (score == 3) break;
            }
        }
        return score;
    }
}
