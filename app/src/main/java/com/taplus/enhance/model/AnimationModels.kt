package com.taplus.enhance.model

import android.content.Context
import android.net.Uri
import android.widget.ImageView
import java.io.File

/** 动图采样结果，UI 只消费数据，不再反向依赖 hook 实现。 */
data class GifFrames(val width: Int, val height: Int, val pixels: List<IntArray>, val delays: List<Int>)

/** 抓取器生成的临时动图预览。 */
class AnimatedPreview(val file: File, val format: String) {
    val media = MediaCapture(Uri.fromFile(file).toString(), "image/$format", "Taplus.$format", video = false, animated = true)
}

/** 宿主引导动图：保留宿主 Lottie 类，由弹窗按需实例化。 */
class GuideAnimation(private val viewType: Class<*>, val composition: Any, val assetName: String?) {
    fun createView(context: Context): ImageView {
        val view = viewType.getConstructor(Context::class.java, android.util.AttributeSet::class.java)
            .newInstance(context, null) as ImageView
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.contentDescription = "首页动图"
        viewType.getMethod("setComposition", composition.javaClass).invoke(view, composition)
        viewType.getMethod("setRepeatCount", Integer.TYPE).invoke(view, -1)
        viewType.getMethod("playAnimation").invoke(view)
        return view
    }
}
