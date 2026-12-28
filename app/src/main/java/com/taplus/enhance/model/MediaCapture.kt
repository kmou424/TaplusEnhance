package com.taplus.enhance.model

/** 长按抓到的原文件（视频/动图/文档），由重打包的 AES Bridge 导出后回传。 */
data class MediaCapture(
    val uri: String,
    val mime: String,
    val name: String,
    val video: Boolean,
    val animated: Boolean,
    val previewGif: ByteArray? = null,
    val vectorPreviewUri: String? = null,
    val motionPhotoImage: MediaCapture? = null,
) {
    val vectorPreviewOnly: Boolean get() = mime == "application/vnd.taplus.vector-preview"
    val stillImage: Boolean get() = !animated && !video &&
        (mime.startsWith("image/") || vectorPreviewUri != null || vectorPreviewOnly)
    val wxgf: Boolean get() = name.endsWith(".wxgf", ignoreCase = true)
    /** Lottie/bodymovin JSON is rendered by the portal's player. */
    val vector: Boolean get() = animated && mime.equals("application/json", ignoreCase = true)

    // JPEG XL stills and animations share the same two signatures. Probe only staged JXL on the capture worker.
    internal fun resolveJxlFrames(context: android.content.Context): MediaCapture {
        if (mime != "image/jxl") return this
        val motion = runCatching {
            val bytes = context.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { it.readBytes() }
                ?: return this
            com.awxkee.jxlcoder.JxlAnimatedImage(bytes).use { it.numberOfFrames > 1 }
        }.getOrNull() ?: return this
        return if (motion == animated) this else copy(animated = motion)
    }
}
