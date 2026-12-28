package com.taplus.inject;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.ImageView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import dev.dragshare.catcher.Bridge;

/**
 * 长按唤醒传送门时把当前窗口的控件树抓下来：
 * 将节点和屏幕坐标交给传送门；绘制和选中交互由传送门处理。
 */
final class LayoutCapture {
    private static final String TAG = "TaplusPickedMedia";
    private static final String PORTAL = "com.miui.contentextension";
    private static final String ACTION_LAYOUT = "com.taplus.enhance.LAYOUT_CAPTURED";
    private static final String ACTION_NODE_REQUEST = "com.taplus.enhance.LAYOUT_NODE";
    private static final String ACTION_BALL = "com.taplus.enhance.BALL_TOUCH";
    private static final String ACTION_REPLAY = "com.taplus.enhance.LAYOUT_REPLAY";
    private static final String ACTION_SHORTCUT = "com.taplus.enhance.LAYOUT_SHORTCUT";
    private static final String PORTAL_PERMISSION = "com.miui.contentextension.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION";
    private static final String PICK_KEY = "taplus_media_pick";
    private static final int MAX_NODES = 4096;
    private static final int MAX_DEPTH = 48;
    private static final java.util.concurrent.ScheduledExecutorService WORKER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
    private static final int MAX_CHARS = 160000;
    private static final char FIELD = '\u0001';
    private static final char LINE = '\n';
    private static final int FLAG_TEXT = 1;
    private static final int FLAG_IMAGE = 2;
    private static final int FLAG_ANIMATED = 4;
    private static final int FLAG_VIEWPORT = 8;

    private static WeakReference<View> lastRoot;
    private static WeakReference<View> lastAnchor;
    private static Uri lastAnchorImage;
    private static WeakReference<Object> lastInterceptor;
    private static volatile String lastPick;
    // Only the layout worker reads or replaces this snapshot.
    private static Intent lastLayout;
    private static WeakReference<Activity> lastActivity;
    private static Map<String, Bridge.ComposeImage> lastComposeImages = java.util.Collections.emptyMap();
    private static android.content.BroadcastReceiver receiver;
    private static boolean attached;
    private static final java.util.WeakHashMap<Activity, WeakReference<Object>> interceptors = new java.util.WeakHashMap<>();

    private LayoutCapture() {
    }

    /** 每个宿主进程注册一次：弹窗挑完控件后回传“把这个控件的图导出来”。 */
    static synchronized void attach(Activity activity, Object interceptor) {
        if (activity == null) return;
        if (interceptor != null) interceptors.put(activity, new WeakReference<>(interceptor));
        if (attached) return;
        final Context app = activity.getApplicationContext();
        if (app == null) return;
        try {
            receiver = new android.content.BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent intent) {
                    String pick = intent.getStringExtra(PICK_KEY);
                    String path = intent.getStringExtra("path");
                    String request = intent.getStringExtra("request");
                    if (pick == null || !pick.equals(lastPick) || path == null || request == null
                            || !request.matches("layout:[0-9a-f-]{36}")) return;
                    if (lastComposeImages.containsKey(path)) {
                        Uri source = resolveComposeImage(path);
                        if (source != null) {
                            Log.i(TAG, "layout Compose image request path=" + path);
                            PickedMedia.fromLayoutImage(app, activity(), request, source);
                        } else Log.i(TAG, "layout Compose image changed path=" + path);
                        return;
                    }
                    View node = resolve(lastRoot == null ? null : lastRoot.get(), path);
                    if (node != null && node.isShown()) {
                        Uri image = lastAnchor != null && lastAnchor.get() == node ? lastAnchorImage : null;
                        Bundle stock = fetchStock(lastInterceptor == null ? null : lastInterceptor.get(), node, 2);
                        // 只要还能取到原图来源就交给捕获流程，不再要求宿主把它判成图片。
                        if (image == null && stock != null) image = PickedMedia.parseUri(stock.getString("imgUrl"));
                        Bitmap bitmap = stock == null ? null : stock.getParcelable("viewBitmap", Bitmap.class);
                        Log.i(TAG, "layout node request path=" + path + " view=" + node.getClass().getName()
                                + " stock=" + (stock == null ? "null" : "type=" + stock.getInt("catchType", 0)
                                + " imgUrl=" + (stock.getString("imgUrl") == null ? "null" : stock.getString("imgUrl")))
                                + " bitmap=" + (bitmap == null ? "null" : bitmap.getWidth() + "x" + bitmap.getHeight())
                                + " resolvedImage=" + image);
                        if (image == null && stock == null
                                && !(node instanceof ImageView && ((ImageView) node).getDrawable() != null)) return;
                        PickedMedia.fromLayoutResult(app, activity(), node, request, stock, image, bitmap);
                    }
                }
            };
            android.content.IntentFilter filter = new android.content.IntentFilter(ACTION_NODE_REQUEST);
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(receiver, filter);
            }
            attached = true;
            android.content.BroadcastReceiver shortcut = new android.content.BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent intent) {
                    try {
                        if (ACTION_BALL.equals(intent.getAction())) captureBall(intent);
                        else if (ACTION_REPLAY.equals(intent.getAction())) {
                            String pick = intent.getStringExtra(PICK_KEY);
                            if (pick == null || !pick.equals(lastPick) || !enabled(app)) return;
                            WORKER.execute(() -> {
                                if (lastLayout != null && pick.equals(lastPick) && pick.equals(lastLayout.getStringExtra(PICK_KEY))) {
                                    app.sendBroadcast(lastLayout);
                                }
                            });
                        } else captureShortcut(app, intent);
                    } catch (Throwable error) {
                        Log.w(TAG, "capture request failed", error);
                    }
                }
            };
            android.content.IntentFilter shortcutFilter = new android.content.IntentFilter(ACTION_SHORTCUT);
            shortcutFilter.addAction(ACTION_REPLAY);
            // Lazy frameworks receive BALL_TOUCH at the resumed proxy, before an interceptor exists.
            try {
                Class.forName("miui.contentcatcher.TaplusBallReceiver", false, Activity.class.getClassLoader());
            } catch (ClassNotFoundException eagerFramework) {
                shortcutFilter.addAction(ACTION_BALL);
            }
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(shortcut, shortcutFilter, PORTAL_PERMISSION, null, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(shortcut, shortcutFilter, PORTAL_PERMISSION, null);
            }
            Log.i(TAG, "layout node receiver ready for " + app.getPackageName());
        } catch (Throwable error) {
            Log.w(TAG, "layout receiver failed: " + error.getClass().getSimpleName());
        }
    }

    private static synchronized void captureShortcut(Context context, Intent intent) {
        String pick = intent.getStringExtra(PICK_KEY);
        String target = intent.getStringExtra("activity");
        long age = android.os.SystemClock.uptimeMillis() - intent.getLongExtra("at", 0);
        Log.i(TAG, "layout request target=" + target + " age=" + age + " ball="
                + intent.getBooleanExtra("taplus_enh_intent_ball", false));
        if (pick == null || target == null || age < 0 || age > 1000 || !enabled(context)) return;
        Activity matched = find(target);
        if (matched == null) return;
        if (!matched.hasWindowFocus() && !intent.getBooleanExtra("taplus_enh_intent_ball", false)) return;
        android.view.Window window = matched.getWindow();
        if (window == null || (window.getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0) return;
        publish(context, matched, window.peekDecorView(), pick, null, null, interceptorOf(matched));
    }

    /** 旧版框架会主动创建客户端，沿用进程接收器，落点校验和长按入口与新框架共用。 */
    private static void captureBall(Intent intent) {
        String target = intent.getStringExtra("activity");
        if (target == null) return;
        Object interceptor;
        synchronized (LayoutCapture.class) {
            Activity activity = find(target);
            if (activity == null) return;
            interceptor = interceptorOf(activity);
        }
        new BallTouch().accept(() -> interceptor, intent);
    }

    /**
     * AES reports a short activity name while MIUI may append an instance suffix such as -New1.
     * Exact match first, then a prefix match, and finally the only live Activity.
     */
    private static Activity find(String target) {
        Activity loose = null;
        Activity focused = null;
        Activity only = null;
        int count = 0;
        StringBuilder names = new StringBuilder();
        for (Activity activity : new java.util.ArrayList<>(interceptors.keySet())) {
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) continue;
            String name = activity.getComponentName().getClassName();
            if (target.equals(name)) return activity;
            if (loose == null && (name.startsWith(target) || target.startsWith(name))) loose = activity;
            if (focused == null && activity.hasWindowFocus()) focused = activity;
            only = activity;
            count++;
            names.append(names.length() == 0 ? "" : ",").append(name);
        }
        if (loose != null) return loose;
        if (focused != null) return focused;
        if (count == 1) return only;
        Log.w(TAG, "no activity match for " + target + " candidates=" + count + " names=" + names);
        return null;
    }

    private static Object interceptorOf(Activity activity) {
        WeakReference<Object> value = interceptors.get(activity);
        return value == null ? null : value.get();
    }

    private static final class Node {
        final String path;
        final String type;
        final int depth;
        final int left;
        final int top;
        final int right;
        final int bottom;
        final int flags;
        final String text;

        Node(String path, String type, int depth, int left, int top, int right, int bottom,
             int flags, String text) {
            this.path = path;
            this.type = type;
            this.depth = depth;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.flags = flags;
            this.text = text;
        }
    }

    /** 抓树并发给传送门。 */
    static void publish(Context context, Activity activity, View anchor, String pick, Bundle result, Uri image, Object interceptor) {
        if (context == null || anchor == null || pick == null) return;
        if (!enabled(context)) {
            Log.i(TAG, pick + " layout capture disabled by settings");
            return;
        }
        try {
            View root = anchor.getRootView();
            if (root == null) return;
            List<Node> nodes = new ArrayList<>();
            Map<String, Bridge.ComposeImage> composeImages = new HashMap<>();
            String path = pathTo(root, anchor);
            // Preserve the actual long-press hit even when it is beyond the walk budget.
            if (path != null) {
                Node selected = captureNode(anchor, path, (int) path.chars().filter(c -> c == '.').count(), result);
                if (selected != null) nodes.add(selected);
            }
            List<CompletableFuture<List<Node>>> pages = new ArrayList<>();
            collect(root, "0", 0, nodes, new int[] {MAX_NODES}, anchor, composeImages, pages);
            lastRoot = new WeakReference<>(root);
            lastAnchor = new WeakReference<>(anchor);
            lastAnchorImage = image;
            lastInterceptor = new WeakReference<>(interceptor);
            lastPick = pick;
            lastActivity = new WeakReference<>(activity);
            lastComposeImages = composeImages;
            if (!composeImages.isEmpty()) Log.i(TAG, pick + " Compose images=" + composeImages.size());
            // Do not occupy the only worker while the renderer is busy. The shortcut opens at 650 ms.
            CompletableFuture<Void> ready = CompletableFuture.allOf(pages.toArray(new CompletableFuture<?>[0]));
            if (!ready.isDone()) {
                ScheduledFuture<?> deadline = WORKER.schedule(() -> {
                    for (CompletableFuture<List<Node>> page : pages) page.complete(java.util.Collections.emptyList());
                }, result == null ? 550 : 1500, TimeUnit.MILLISECONDS);
                ready.thenRun(() -> deadline.cancel(false));
            }
            ready.thenRunAsync(() -> {
                if (!pick.equals(lastPick)) return;
                for (CompletableFuture<List<Node>> page : pages) {
                    List<Node> html = page.getNow(null);
                    if (html != null) nodes.addAll(html);
                }
                sendLayout(context, pick, nodes);
            }, WORKER);
        } catch (Throwable error) {
            Log.w(TAG, "layout capture failed: " + error.getClass().getSimpleName());
        }
    }

    private static String pathTo(View root, View view) {
        if (view == root) return "0";
        if (!(view.getParent() instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) view.getParent();
        String path = pathTo(root, parent);
        int index = parent.indexOfChild(view);
        return path == null || index < 0 ? null : path + "." + index;
    }

    private static void collect(View view, String path, int depth, List<Node> out,
                                int[] budget, View anchor, Map<String, Bridge.ComposeImage> composeImages,
                                List<CompletableFuture<List<Node>>> pages) {
        if (view == null || budget[0] <= 0 || depth > MAX_DEPTH) return;
        budget[0]--;
        if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0
                || view.getAlpha() <= 0f) return;
        if (view instanceof WebView) {
            android.graphics.Region area = visibleArea(view);
            if (area != null) pages.add(captureHtml((WebView) view, path, depth, area));
        } else if (view instanceof android.widget.FrameLayout && isGeckoView(view)) {
            android.graphics.Region area = visibleArea(view);
            if (area != null) captureGecko(view, path, depth, area, out);
            return;
        }
        if (!(view instanceof ViewGroup)) {
            if (view != anchor) {
                Node node = captureNode(view, path, depth, null);
                if (node != null) out.add(node);
            }
            return;
        }
        if (!(view instanceof WebView)) {
            List<Bridge.ComposeText> flutter = Bridge.flutterTexts(view);
            List<Bridge.ComposeText> texts = new ArrayList<>();
            List<Bridge.ComposeImage> images = new ArrayList<>();
            Bridge.selectedComposeNodes(view, texts, images);
            if (!flutter.isEmpty() || !texts.isEmpty() || !images.isEmpty()) {
                android.graphics.Region host = visibleArea(view);
                for (Bridge.ComposeText text : flutter) {
                    Rect bounds = clipped(host, text.bounds);
                    if (bounds != null) out.add(new Node(path + "." + text.key, "FlutterText", depth + 2,
                            bounds.left, bounds.top, bounds.right, bounds.bottom, FLAG_TEXT, text.text));
                }
                for (Bridge.ComposeText text : texts) {
                    Rect bounds = clipped(host, text.bounds);
                    if (bounds != null) out.add(new Node(path + "." + text.key, "ComposeText", depth + 2,
                            bounds.left, bounds.top, bounds.right, bounds.bottom, FLAG_TEXT, text.text));
                }
                for (Bridge.ComposeImage image : images) {
                    Rect bounds = clipped(host, image.bounds);
                    if (bounds == null) continue;
                    String imagePath = path + "." + image.key;
                    composeImages.put(imagePath, image);
                    out.add(new Node(imagePath, "ComposeImage", depth + 2, bounds.left, bounds.top,
                            bounds.right, bounds.bottom, FLAG_IMAGE, ""));
                }
            }
        }
        ViewGroup group = (ViewGroup) view;
        for (int index = 0; index < group.getChildCount() && budget[0] > 0; index++) {
            collect(group.getChildAt(index), path + "." + index, depth + 1, out, budget, anchor, composeImages, pages);
        }
    }

    private static boolean isGeckoView(View view) {
        for (Class<?> type = view.getClass(); type != View.class; type = type.getSuperclass()) {
            if (type.getName().equals("org.mozilla.geckoview.GeckoView")) return true;
        }
        return false;
    }

    private static void captureGecko(View view, String path, int depth, android.graphics.Region area, List<Node> out) {
        int start = out.size();
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                AccessibilityNodeInfo root = view.createAccessibilityNodeInfo();
                if (root != null) {
                    if (sensitive(root)) return;
                    if (root.getChildCount() > 0) {
                        root.setQueryFromAppProcessEnabled(view, true);
                        boolean restricted = collectGecko(root, path, depth, area, out, new int[]{512},
                                android.os.SystemClock.uptimeMillis() + 40);
                        if (restricted) return;
                    }
                }
            } catch (RuntimeException | LinkageError unavailable) {
                // A detached provider must not discard the browser toolbar.
            }
            if (out.size() > start) return;
        }
        // Gecko does not always publish an accessibility tree. Send geometry, not a selectable control.
        Rect r = area.getBounds();
        out.add(new Node(path, "GeckoViewport", depth, r.left, r.top, r.right, r.bottom, FLAG_VIEWPORT, ""));
    }

    private static boolean sensitive(AccessibilityNodeInfo node) {
        return node.isPassword() || node.isEditable() || node.isAccessibilityDataSensitive();
    }

    // Do not fall back to pixels for a page with protected fields.
    private static boolean collectGecko(AccessibilityNodeInfo parent, String path, int depth, android.graphics.Region area,
                                     List<Node> out, int[] budget, long deadline) {
        if (depth >= MAX_DEPTH) return false;
        boolean restricted = false;
        for (int i = 0; i < parent.getChildCount(); i++) {
            if (budget[0]-- <= 0 || android.os.SystemClock.uptimeMillis() >= deadline) break;
            AccessibilityNodeInfo child = parent.getChild(i, 0);
            if (child == null) continue;
            if (sensitive(child)) {
                restricted = true;
                continue;
            }
            String key = path + "." + i;
            int before = out.size();
            boolean hidden = collectGecko(child, key, depth + 1, area, out, budget, deadline);
            restricted |= hidden;
            if (hidden || out.size() != before || !child.isVisibleToUser() || child.isShowingHintText()) continue;
            Rect rect = new Rect();
            child.getBoundsInScreen(rect);
            Rect r = clipped(area, rect);
            if (r == null || "android.webkit.WebView".equals(child.getClassName())) continue;
            boolean image = "android.widget.Image".equals(child.getClassName())
                    || "android.widget.ImageView".equals(child.getClassName());
            CharSequence value = child.getText();
            if (value == null || value.length() == 0) value = child.getContentDescription();
            String text = image || value == null ? "" : value.toString().trim();
            if (!image && text.isEmpty()) continue;
            out.add(new Node(key, image ? "HtmlImage" : "HtmlText", depth + 1, r.left, r.top, r.right, r.bottom,
                    image ? FLAG_IMAGE : FLAG_TEXT, text));
        }
        return restricted;
    }

    // Text ranges avoid duplicating a paragraph's content at every ancestor. No field values or URLs.
    private static final String HTML_NODES = "(function(){"
            + "const v=window.visualViewport,x=v?v.offsetLeft:0,y=v?v.offsetTop:0,"
            + "w=v?v.width:innerWidth,h=v?v.height:innerHeight,out=[w];"
            + "if(!document.body||!w||!h)return out;"
            + "const walk=document.createTreeWalker(document.body,5),range=document.createRange();"
            + "let n,count=0,chars=0;while((n=walk.nextNode())&&++count<=4096&&chars<60000){"
            + "const img=n.nodeName==='IMG',el=img?n:n.parentElement;"
            + "if(!el||(img?(!n.complete||!n.naturalWidth):n.nodeType!==3))continue;"
            + "const value=img?'':n.data.trim();if(!img&&!value)continue;"
            + "if(!img)range.selectNodeContents(n);"
            + "const r=(img?n:range).getBoundingClientRect(),l=Math.max(x,r.left),t=Math.max(y,r.top),"
            + "b=Math.min(y+h,r.bottom),a=Math.min(x+w,r.right);if(a<=l||b<=t)continue;"
            + "if(el.isContentEditable||el.closest('input,textarea,select,script,style,noscript,[hidden]'))continue;"
            + "if(el.checkVisibility&&!el.checkVisibility({checkOpacity:true,checkVisibilityCSS:true}))continue;"
            + "const style=getComputedStyle(el);if(style.visibility!=='visible'||style.opacity==='0'||"
            + "(!img&&(style.webkitTextSecurity!=='none'&&style.webkitTextSecurity||style.color==='rgba(0, 0, 0, 0)')))continue;"
            + "const top=document.elementFromPoint((l+a)/2,(t+b)/2);if(top!==el&&!el.contains(top))continue;"
            + "const text=value.slice(0,60000-chars);chars+=text.length;"
            + "out.push([l-x,t-y,a-x,b-y,text]);}return out;})()";

    private static CompletableFuture<List<Node>> captureHtml(WebView web, String path, int depth, android.graphics.Region area) {
        CompletableFuture<List<Node>> page = new CompletableFuture<>();
        Rect frame = screenBoundsOf(web);
        try {
            web.evaluateJavascript(HTML_NODES, value -> WORKER.execute(() -> {
                if (page.isDone()) return;
                List<Node> nodes = new ArrayList<>();
                try {
                    if (value == null || value.equals("null")) return;
                    JSONArray rows = new JSONArray(value);
                    double scale = frame.width() / rows.getDouble(0);
                    if (!Double.isFinite(scale) || scale <= 0) return;
                    for (int i = 1; i < rows.length() && i <= MAX_NODES; i++) {
                        JSONArray row = rows.getJSONArray(i);
                        Rect bounds = clipped(area, new Rect(
                                frame.left + (int) Math.round(row.getDouble(0) * scale),
                                frame.top + (int) Math.round(row.getDouble(1) * scale),
                                frame.left + (int) Math.round(row.getDouble(2) * scale),
                                frame.top + (int) Math.round(row.getDouble(3) * scale)));
                        if (bounds == null) continue;
                        String text = row.getString(4);
                        boolean image = text.isEmpty();
                        nodes.add(new Node(path + ".html" + i, image ? "HtmlImage" : "HtmlText", depth + 1,
                                bounds.left, bounds.top, bounds.right, bounds.bottom, image ? FLAG_IMAGE : FLAG_TEXT, text));
                    }
                } catch (org.json.JSONException ignored) {
                } finally {
                    page.complete(nodes);
                }
            }));
        } catch (RuntimeException unavailable) {
            page.complete(java.util.Collections.emptyList());
        }
        return page;
    }

    private static boolean isDrawn(View view) {
        return view.isShown() && view.getWindowVisibility() == View.VISIBLE
                && view.getWidth() > 0 && view.getHeight() > 0 && view.getAlpha() > 0f;
    }

    private static Rect visibleScreenRect(View view) {
        Rect rect = new Rect();
        if (!view.getGlobalVisibleRect(rect)) return null;
        int[] origin = new int[2];
        view.getRootView().getLocationOnScreen(origin);
        rect.offset(origin[0], origin[1]);
        Rect clip = view.getClipBounds();
        if (clip != null) {
            view.getLocationOnScreen(origin);
            clip.offset(origin[0], origin[1]);
            if (!rect.intersect(clip)) return null;
        }
        return rect;
    }

    // Only opaque siblings drawn above this branch can safely remove pixels.
    private static android.graphics.Region visibleArea(View view) {
        if (!isDrawn(view)) return null;
        Rect rect = visibleScreenRect(view);
        if (rect == null) return null;
        android.graphics.Region area = new android.graphics.Region(rect);
        for (View child = view; child != null;) {
            if (child.getAlpha() <= 0f) return null;
            if (child != view && child.getClipBounds() != null) {
                Rect clip = visibleScreenRect(child);
                if (clip == null || !area.op(clip, android.graphics.Region.Op.INTERSECT)) return null;
            }
            if (!(child.getParent() instanceof ViewGroup)) break;
            ViewGroup parent = (ViewGroup) child.getParent();
            boolean later = false;
            for (int i = 0; i < parent.getChildCount(); i++) {
                View sibling = parent.getChildAt(i);
                if (sibling == child) { later = true; continue; }
                if (sibling.getZ() < child.getZ() || (!later && sibling.getZ() == child.getZ())) continue;
                if (sibling.getVisibility() != View.VISIBLE || sibling.getAlpha() < 1f
                        || !sibling.isOpaque() || sibling.getClipToOutline() || sibling.getRotation() != 0f) continue;
                Rect cover = visibleScreenRect(sibling);
                if (cover != null && !area.op(cover, android.graphics.Region.Op.DIFFERENCE)) return null;
            }
            child = parent;
        }
        return area;
    }

    private static Rect clipped(android.graphics.Region host, Rect bounds) {
        if (host == null) return null;
        if (host.quickContains(bounds)) return bounds;
        android.graphics.Region part = new android.graphics.Region(host);
        return part.op(bounds, android.graphics.Region.Op.INTERSECT) ? part.getBounds() : null;
    }

    private static Node captureNode(View view, String path, int depth, Bundle stock) {
        // Containers never contribute text. Only the picked one can carry a stock image.
        int stockType = stock == null ? 0 : stock.getInt("catchType", 0);
        if (view instanceof ViewGroup && stockType != 2) return null;
        if (view instanceof TextView && stockType != 2 && ((TextView) view).length() == 0) return null;
        android.graphics.Region area = visibleArea(view);
        if (area == null) return null;
        Rect screenBounds = area.getBounds();
        View root = view.getRootView();
        boolean windowSized = screenBounds.width() >= root.getWidth() * 0.95f
                && screenBounds.height() >= root.getHeight() * 0.95f;
        if (windowSized && !(view instanceof TextView)) {
            CharSequence description = view.getContentDescription();
            boolean playbackButton = description != null && (description.toString().contains("暂停视频")
                    || description.toString().contains("播放视频"));
            // Full-window gesture layers can expose a button label without drawing any content.
            if (playbackButton && PickedMedia.videoUri(view) == null) return null;
        }
        android.graphics.drawable.Drawable drawable = view instanceof ImageView ? ((ImageView) view).getDrawable() : null;
        boolean hasDrawable = drawable != null && drawable.getAlpha() > 0
                && !(drawable instanceof android.graphics.drawable.ColorDrawable);
        boolean image = hasDrawable || (stockType == 2 && (PickedMedia.parseUri(stock.getString("imgUrl")) != null
                || PickedMedia.videoUri(view) != null));
        if (windowSized && !image && !(view instanceof TextView)) return null;
        String text = "";
        if (!image) {
            text = textOf(view);
            if (text == null) return null;
            if (text.isEmpty() && !(view instanceof TextView) && !(view instanceof ViewGroup)) {
                text = stockText(stock);
            }
        }
        if (!image && text.isEmpty()) return null;
        int flags = image ? FLAG_IMAGE : FLAG_TEXT;
        if (image && PickedMedia.hasLayoutAnimation(view, drawable)) flags |= FLAG_ANIMATED;
        return new Node(path, view.getClass().getName(), depth, screenBounds.left, screenBounds.top,
                screenBounds.right, screenBounds.bottom, flags, text);
    }

    // Use the whole control, including transparent margins around the drawn content.
    static Rect screenBoundsOf(View view) {
        int[] position = new int[2];
        view.getLocationOnScreen(position);
        return new Rect(position[0], position[1], position[0] + view.getWidth(), position[1] + view.getHeight());
    }

    private static String stockText(Bundle stock) {
        if (stock == null || stock.getInt("catchType", 0) == 2) return "";
        CharSequence text = stock.getCharSequence("viewContent");
        return text == null || text.toString().trim().isEmpty() ? "" : text.toString();
    }

    private static void sendLayout(Context context, String pick, List<Node> nodes) {
        StringBuilder out = new StringBuilder(4096);
        for (Node node : nodes) {
            out.append(node.path).append(FIELD).append(node.depth).append(FIELD)
                    .append(node.type).append(FIELD)
                    .append(node.left).append(',').append(node.top).append(',')
                    .append(node.right).append(',').append(node.bottom).append(FIELD)
                    .append(node.flags).append(FIELD)
                    .append(node.text.replace(FIELD, ' ').replace(LINE, ' '))
                    .append(LINE);
        }
        if (out.length() > MAX_CHARS) {
            Log.w(TAG, pick + " layout too large, truncated");
            out.setLength(MAX_CHARS);
        }
        Intent intent = new Intent(ACTION_LAYOUT).setPackage(PORTAL)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(PICK_KEY, pick)
                .putExtra("package", context.getPackageName())
                .putExtra("layout", out.toString());
        if (!pick.equals(lastPick)) return;
        lastLayout = intent;
        context.sendBroadcast(intent);
        Log.i(TAG, pick + " layout nodes=" + nodes.size() + " chars=" + out.length());
    }

    /** 抓帧需要窗口：记录最近一次被选中的应用 Activity。 */
    static Activity activity() {
        return lastActivity == null ? null : lastActivity.get();
    }

    private static Bundle fetchStock(Object interceptor, View view, int catchType) {
        if (interceptor == null) return null;
        try {
            Object fetcher = null;
            // AES 5.2.1 moves this field to u; use its stable framework interface.
            for (java.lang.reflect.Field field : interceptor.getClass().getFields()) {
                if ("miui.contentcatcher.IViewContentFetcher".equals(field.getType().getName())) {
                    fetcher = field.get(interceptor);
                    break;
                }
            }
            if (fetcher == null) return null;
            // 和宿主长按抓取一样，第三位固定传 true 才会返回图片内容与原图地址。
            return (Bundle) fetcher.getClass().getMethod("fetchViewContent", View.class, int.class, boolean.class)
                    .invoke(fetcher, view, catchType, true);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "stock view fetch failed: " + e.getClass().getSimpleName());
            return null;
        }
    }

    private static String textOf(View view) {
        if (view instanceof TextView) {
            if (((TextView) view).getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod) return null;
            if ((((TextView) view).getCurrentTextColor() >>> 24) == 0) return "";
            CharSequence value = ((TextView) view).getText();
            return value == null || value.toString().trim().isEmpty() ? "" : value.toString();
        }
        if (view instanceof ViewGroup) return "";
        try {
            AccessibilityNodeInfo info = view.createAccessibilityNodeInfo();
            if (info != null) {
                try {
                    if (info.isPassword()) return null;
                    CharSequence value = info.getText();
                    if (value != null && !value.toString().trim().isEmpty()) return value.toString();
                } finally {
                    info.recycle();
                }
            }
        } catch (Throwable ignored) {
            // 读不到文字就当没有。
        }
        return "";
    }

    private static Uri resolveComposeImage(String path) {
        Bridge.ComposeImage snapshot = lastComposeImages.get(path);
        if (snapshot == null) return null;
        View host = resolve(lastRoot == null ? null : lastRoot.get(), path.substring(0, path.lastIndexOf(".c.")));
        if (host == null || !host.isShown()) return null;
        // A lazy item can be recycled while the portal is open. Require the same
        // node, bounds and bound URL before exporting its source.
        for (Bridge.ComposeImage current : Bridge.selectedComposeImages(host)) {
            if (current.key.equals(snapshot.key) && current.bounds.equals(snapshot.bounds)
                    && current.source.equals(snapshot.source)) return snapshot.source;
        }
        return null;
    }

    private static View resolve(View root, String path) {
        if (root == null || path == null) return null;
        View current = root;
        if (!path.equals("0") && !path.startsWith("0.")) return null;
        if (path.equals("0")) return current;
        for (String part : path.substring(2).split("\\.")) {
            if (part.isEmpty()) continue;
            int index;
            try {
                index = Integer.parseInt(part);
            } catch (NumberFormatException error) {
                return null;
            }
            if (!(current instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) current;
            if (index < 0 || index >= group.getChildCount()) return null;
            current = group.getChildAt(index);
            if (current == null) return null;
        }
        return current;
    }

    /** 设置页「附加模块 → 捕获布局」开关（默认开启）。 */
    private static boolean enabled(Context context) {
        try {
            String value = android.provider.Settings.Global.getString(
                    context.getContentResolver(), "taplus_enh_layout_capture");
            return !"false".equals(value);
        } catch (Throwable ignored) {
            return true;
        }
    }
}
