package com.taplus.enhance.hooks

import com.taplus.enhance.reflect.*

import com.taplus.enhance.halo.HaloDock
import com.taplus.enhance.halo.HaloRoutes
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Toast
import com.taplus.enhance.accessibility.CaptureRequest
import com.taplus.enhance.storage.ShareCache
import com.taplus.enhance.util.L
import com.taplus.enhance.runtime.HostWorkers
import com.taplus.enhance.runtime.Runtime

/** The host owns the content. Only coordinates travel on the per-gesture system channel. */
internal object LongPressDrag {
    private val main = Handler(Looper.getMainLooper())
    private val captureWorker = HostWorkers.Worker()
    private val worker = HostWorkers.Worker()
    private var current: Session? = null

    fun begin(ctx: Context, cl: ClassLoader, source: ComponentName, point: PointF, pointer: ResultReceiver,
              layoutPick: String?, valid: () -> Boolean, open: (String?, Bitmap?, Rect, Bitmap) -> Unit) {
        current?.close()
        val session = Session(ctx, cl, source, point, valid, open)
        current = session
        main.postDelayed(session.expire, 30000L)
        session.start(layoutPick)
        pointer.send(0, Bundle().apply { putParcelable(DragPointer.EXTRA, DragPointer.endpoint(session.events)) })
    }

    private data class Content(val text: String?, val image: Bitmap?, val bounds: Rect, val screen: Bitmap?) {
        val mime get() = if (image == null) "text/plain" else "image/png"
    }

    private class Session(val ctx: Context, val cl: ClassLoader, val source: ComponentName, val point: PointF,
                          val valid: () -> Boolean, val open: (String?, Bitmap?, Rect, Bitmap) -> Unit) {
        private var overlay: HaloDock? = null
        private var content: Content? = null
        private var active = false
        private var pulled = false
        private var x = point.x
        private var y = point.y
        @Volatile private var closed = false
        val expire = Runnable { close() }
        private fun usable() = !closed && !Runtime.retired && runCatching(valid).getOrDefault(false)

        val events = object : ResultReceiver(main) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (closed) return
                if (resultCode == MotionEvent.ACTION_CANCEL || resultData == null) { close(); return }
                x = resultData.getFloat("x")
                y = resultData.getFloat("y")
                when (resultCode) {
                    MotionEvent.ACTION_MOVE -> {
                        if (!pulled) {
                            val dx = x - point.x
                            val dy = y - point.y
                            pulled = DragGesture.isPull(dx, dy, ctx.resources.displayMetrics.density)
                        }
                        if (!active) {
                            active = true
                            content?.let { display(it) }
                            return
                        }
                        runCatching { overlay?.move(x, y, pulled) }.onFailure {
                            close(); L.w("Drag", "move: $it")
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        val drop = runCatching { overlay?.dropAt(x, y) }.onFailure { L.w("Drag", "drop target: $it") }.getOrNull()
                        val hit = content
                        val commit = pulled && usable()
                        close(dropped = commit && drop != null && hit != null)
                        if (commit && drop != null && hit != null) {
                            runCatching { drop() }.onFailure { report(it) }
                        } else {
                            L.i("Drag", "release skipped: pulled=$pulled commit=$commit target=${drop != null} content=${hit != null}")
                        }
                    }
                    else -> close()
                }
            }
        }

        fun start(layoutPick: String?) {
            captureWorker.execute {
                val hit = runCatching { capture(layoutPick) }.onFailure { L.w("Drag", "capture: $it") }.getOrNull()
                if (hit == null || closed) { main.post { close() }; return@execute }
                main.post {
                    if (closed) return@post
                    content = hit
                    if (active) display(hit)
                }
            }
        }

        private fun webContent(pick: String, screen: Bitmap?): Content? {
            val (pkg, raw) = MediaCaptureHook.layoutFor(pick) ?: return null
            if (pkg != source.packageName) return null
            val hit = PopupHook.layoutNodes(raw).filter {
                (it.type == "HtmlText" || it.type == "HtmlImage") && point.x >= it.left && point.x < it.right &&
                    point.y >= it.top && point.y < it.bottom
            }.minByOrNull { (it.right - it.left).toLong() * (it.bottom - it.top) } ?: return null
            val r = Rect(hit.left, hit.top, hit.right, hit.bottom)
            if (hit.hasText) return Content(hit.text, null, r, screen)
            if (screen == null || !r.intersect(0, 0, screen.width, screen.height)) return null
            return Content(null, Bitmap.createBitmap(screen, r.left, r.top, r.width(), r.height()), r, screen)
        }

        private fun capture(layoutPick: String?): Content? {
            if (!usable()) return null
            // Freeze the source before waiting for accessibility or showing either drag window.
            val screen = runCatching {
                val capture = cl.cls("com.miui.contentextension.utils.DisplayCaptureUtils")
                    ?.method("getFullScreenshot", Context::class.java) ?: return@runCatching null
                val original = capture.invoke(null, ctx.applicationContext) as? Bitmap ?: return@runCatching null
                try { original.copy(Bitmap.Config.ARGB_8888, false) } finally { original.recycle() }
            }.onFailure { L.w("Drag", "press screenshot: $it") }.getOrNull()
            if (closed) return null
            val node = runCatching { CaptureRequest.query(ctx, source, listOf(point),
                SystemClock.uptimeMillis() + CaptureRequest.TIMEOUT_MS) }.getOrNull()
            if (closed) return null
            if (layoutPick != null) webContent(layoutPick, screen)?.let { return it }
            if (node != null && node.text != "图片") return Content(node.text, null, Rect(node.bounds), screen)
            if (screen == null || !usable() || point.x >= screen.width || point.y >= screen.height) return null
            val match = OcrFallbackHook.scanPress(screen, point, ctx, cl)
            if (layoutPick != null) webContent(layoutPick, screen)?.let { return it }
            val r = Rect(match.bounds)
            if (!r.intersect(0, 0, screen.width, screen.height)) return null
            if (!match.text.isNullOrBlank()) return Content(match.text, null, r, screen)
            if (r.width() == screen.width && r.height() == screen.height) return null
            return Content(null, Bitmap.createBitmap(screen, r.left, r.top, r.width(), r.height()), r, screen)
        }

        private fun background(block: () -> Unit) {
            worker.execute { runCatching(block).onFailure { main.post { report(it) } } }
        }

        private fun routes(hit: Content) = HaloRoutes(ctx, source.packageName, hit.text, hit.image,
            // The host's onStartPick requests a privacy update, which rejects the main looper.
            portal = { background { open(hit.text, hit.image, hit.bounds, checkNotNull(hit.screen) { "Missing press screenshot" }) } },
            share = { component -> share(hit, component) },
            background = ::background)

        private fun display(hit: Content) {
            if (!usable()) { close(); return }
            runCatching {
                val routes = routes(hit)
                val dock = HaloDock(ctx, point, hit.text, hit.image, routes.pins(), onError = {
                    close()
                    L.w("Drag", "overlay: $it")
                }, subAction = routes::execute)
                overlay = dock
                dock.show()
                dock.move(x, y, pulled)
                background {
                    if (closed) return@background
                    val apps = runCatching { routes.items { closed } }.onFailure { L.w("Drag", "routes: $it") }.getOrDefault(emptyList())
                    main.post {
                        if (!closed) runCatching { dock.setApps(apps) }
                            .onFailure { L.w("Drag", "share targets: $it") }
                    }
                }
            }.onFailure { close(); L.w("Drag", "overlay: $it") }
        }

        fun close(dropped: Boolean = false) {
            closed = true
            main.removeCallbacks(expire)
            overlay?.dismiss(dropped)
            overlay = null
            content = null
            if (current === this) current = null
        }

        private fun report(t: Throwable) {
            L.e("Drag", "drop failed", t)
            Toast.makeText(ctx, "无法打开目标", Toast.LENGTH_SHORT).show()
        }

        private fun share(hit: Content, app: ComponentName?) {
            val send = Intent(Intent.ACTION_SEND).setType(hit.mime).setComponent(app)
            fun launch() {
                val target = if (app == null) Intent.createChooser(send, "分享") else send
                HaloRoutes.launch(ctx, target, app != null)
            }
            val image = hit.image
            if (image == null) {
                send.putExtra(Intent.EXTRA_TEXT, hit.text)
                launch()
                return
            }
            worker.execute {
                runCatching {
                    val local = ShareCache.stage(ctx, "png") { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    try {
                        val uri = ShareCache.external(ctx, local)
                        send.putExtra(Intent.EXTRA_STREAM, uri)
                        send.clipData = ClipData.newRawUri(null, uri)
                        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        launch()
                    } catch (e: Exception) {
                        ShareCache.discard(ctx, local)
                        throw e
                    }
                }.onFailure { main.post { report(it) } }
            }
        }
    }
}
