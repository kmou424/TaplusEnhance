package com.taplus.enhance.hooks

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.SystemClock
import com.awxkee.jxlcoder.JxlAnimatedImage
import com.github.penfeizhou.animation.apng.decode.APNGDecoder
import com.github.penfeizhou.animation.loader.ByteBufferLoader
import com.github.penfeizhou.animation.webp.decode.WebPDecoder
import com.radzivon.bartoshyk.avif.coder.AvifAnimatedDecoder
import com.taplus.enhance.media.LottieHost
import com.taplus.enhance.model.MediaCapture
import com.taplus.inject.FrameEncoder
import com.taplus.inject.HeifSequence
import java.io.OutputStream
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Decode the selected original into GIF frames; input formats are never output options. */
internal object GifTranscoder {
    private const val MAX_BYTES = 32 * 1024 * 1024
    private const val MAX_EDGE = 1080

    fun write(context: Context, media: MediaCapture, output: OutputStream) {
        require(media.video || media.animated) { "不是动图或视频" }
        val uri = Uri.parse(media.uri)
        if (media.video || media.mime == "image/heic" || media.mime == "image/heif") {
            writeSequence(context, uri, output)
            return
        }
        if (media.vector) {
            val composition = requireNotNull(context.contentResolver.openInputStream(uri)).use { LottieHost.read(context, it) }
            writeLottie(composition, output)
            return
        }
        val bytes = if (media.wxgf) requireNotNull(media.previewGif) { "微信尚未提供可解码的表情帧" }
        else requireNotNull(context.contentResolver.openInputStream(uri)).use {
            val source = it.readBytesBounded()
            require(source.isNotEmpty()) { "动图为空" }
            source
        }
        if (bytes.size >= 6 && String(bytes, 0, 6, Charsets.US_ASCII) in setOf("GIF87a", "GIF89a")) {
            output.write(bytes)
            return
        }
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        when (media.mime) {
            "image/apng", "image/png" -> {
                val decoder = object : APNGDecoder(loader(bytes), null) {
                    fun frame(index: Int): Bitmap {
                        frameIndex = index
                        renderFrame(getFrame(index))
                        frameBuffer.rewind()
                        return Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
                            .also { it.copyPixelsFromBuffer(frameBuffer) }
                    }
                    fun closeFrames() { release() }
                }
                try {
                    val bounds = decoder.bounds
                    encode(output, bounds.width(), bounds.height(), decoder.frameCount, deadline,
                        { decoder.getFrame(it).frameDuration }, decoder::frame)
                } finally { decoder.closeFrames() }
            }
            "image/webp" -> {
                val decoder = object : WebPDecoder(loader(bytes), null) {
                    fun frame(index: Int): Bitmap {
                        frameIndex = index
                        renderFrame(getFrame(index))
                        frameBuffer.rewind()
                        return Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
                            .also { it.copyPixelsFromBuffer(frameBuffer) }
                    }
                    fun closeFrames() { release() }
                }
                try {
                    val bounds = decoder.bounds
                    encode(output, bounds.width(), bounds.height(), decoder.frameCount, deadline,
                        { decoder.getFrame(it).frameDuration }, decoder::frame)
                } finally { decoder.closeFrames() }
            }
            "image/jxl" -> JxlAnimatedImage(bytes).use { decoder ->
                val (width, height) = scaledSize(decoder.getWidth(), decoder.getHeight())
                encode(output, width, height, decoder.numberOfFrames, deadline, decoder::getFrameDuration,
                    { decoder.getFrame(it, width, height) })
            }
            "image/avif" -> AvifAnimatedDecoder(bytes).use { decoder ->
                val size = decoder.getImageSize()
                val (width, height) = scaledSize(size.width, size.height)
                encode(output, width, height, decoder.getFramesCount(), deadline, decoder::getFrameDuration,
                    { decoder.getScaledFrame(it, width, height) })
            }
            else -> error("暂不支持此动图转为 GIF")
        }
    }

    private fun java.io.InputStream.readBytesBounded(): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        val block = ByteArray(8192)
        while (true) {
            val size = read(block)
            if (size < 0) return buffer.toByteArray()
            require(buffer.size() + size <= MAX_BYTES) { "动图超过 32 MB" }
            buffer.write(block, 0, size)
        }
    }

    private fun loader(bytes: ByteArray) = object : ByteBufferLoader() {
        override fun getByteBuffer(): ByteBuffer = ByteBuffer.wrap(bytes)
    }

    private fun scaledSize(width: Int, height: Int): Pair<Int, Int> {
        require(width > 0 && height > 0 && width.toLong() * height <= 16_777_216L) { "动图尺寸无效" }
        val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(width, height))
        return maxOf(1, (width * scale).roundToInt()) to maxOf(1, (height * scale).roundToInt())
    }

    private fun checkDeadline(deadline: Long) {
        check(!Thread.currentThread().isInterrupted && SystemClock.elapsedRealtime() < deadline) { "GIF 转换超时" }
    }

    private fun encode(output: OutputStream, width: Int, height: Int, count: Int, deadline: Long,
                       delay: (Int) -> Int, frame: (Int) -> Bitmap) {
        require(count in 1..2000) { "动图帧数无效" }
        val (targetWidth, targetHeight) = scaledSize(width, height)
        val encoder = FrameEncoder.create(output, targetWidth, targetHeight)
        for (i in 0 until count) {
            checkDeadline(deadline)
            val bitmap = frame(i)
            try {
                val scaled = if (bitmap.width == targetWidth && bitmap.height == targetHeight) bitmap
                    else Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
                try { encoder.add(scaled, delay(i).coerceAtLeast(10)) }
                finally { if (scaled !== bitmap) scaled.recycle() }
            } finally { bitmap.recycle() }
        }
        encoder.finish()
    }

    private fun writeSequence(context: Context, uri: Uri, output: OutputStream) {
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        HeifSequence(context, uri).use { decoder ->
            var previous = decoder.next() ?: error("动图没有可解码的帧")
            var pts = decoder.presentationTimeUs
            val encoder = FrameEncoder.create(output, previous.width, previous.height)
            var lastDelay = 100
            var count = 0
            try {
                while (true) {
                    checkDeadline(deadline)
                    require(++count <= 2000) { "动图帧数过多" }
                    val next = decoder.next()
                    val nextPts = decoder.presentationTimeUs
                    val tail = decoder.durationUs / 1000L - pts / 1000L
                    val delay = if (next != null) (nextPts / 1000L - pts / 1000L).toInt().coerceAtLeast(10)
                        else if (tail > 0) tail.coerceAtMost(655_350L).toInt() else lastDelay
                    try { encoder.add(previous, delay) }
                    catch (error: Throwable) { next?.recycle(); throw error }
                    previous.recycle()
                    if (next == null) break
                    previous = next
                    pts = nextPts
                    lastDelay = delay
                }
                encoder.finish()
            } finally { if (!previous.isRecycled) previous.recycle() }
        }
    }

    fun writeLottie(composition: Any, output: OutputStream) {
        val type = composition.javaClass
        val bounds = type.getMethod("getBounds").invoke(composition) as android.graphics.Rect
        val duration = (type.getMethod("getDuration").invoke(composition) as Number).toFloat()
        require(duration > 0f && duration <= 60_000f) { "动画时长无效" }
        val frameRate = (type.getMethod("getFrameRate").invoke(composition) as Number).toFloat().coerceIn(1f, 30f)
        val count = ceil(duration * frameRate / 1000f).toInt().coerceAtLeast(1)
        val drawableType = type.classLoader.loadClass("com.airbnb.lottie.LottieDrawable")
        val drawable = drawableType.getConstructor().newInstance() as android.graphics.drawable.Drawable
        drawableType.getMethod("setComposition", type).invoke(drawable, composition)
        val progress = drawableType.getMethod("setProgress", java.lang.Float.TYPE)
        val (width, height) = scaledSize(bounds.width(), bounds.height())
        drawable.setBounds(0, 0, width, height)
        encode(output, width, height, count, SystemClock.elapsedRealtime() + 60_000L,
            { i -> (((i + 1) * duration / count).roundToInt() - (i * duration / count).roundToInt()).coerceAtLeast(10) },
            { i ->
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                    progress.invoke(drawable, i.toFloat() / count)
                    drawable.draw(Canvas(bitmap))
                }
            })
    }
}
