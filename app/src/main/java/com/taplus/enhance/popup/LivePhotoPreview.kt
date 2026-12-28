package com.taplus.enhance.popup

import com.taplus.enhance.model.MediaCapture

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.taplus.enhance.util.L
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Keep the photograph visible until the held movie actually produces a frame. */
@Composable
internal fun LivePhotoPreview(media: MediaCapture, modifier: Modifier, fallback: ImageBitmap?, active: Boolean) {
    val photo = media.motionPhotoImage ?: return
    val uri = remember(media.uri) { Uri.parse(media.uri) }
    var frameReady by remember(media.uri, active) { mutableStateOf(false) }
    var failed by remember(media.uri, active) { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.Center) {
        StaticPreview(photo, fallback, Modifier.fillMaxSize().zIndex(if (active && frameReady && !failed) 0f else 2f))
        if (active) AndroidView(
            factory = { context ->
                LivePhotoPlayer(context, uri, object : LivePhotoPlayer.Listener {
                    override fun onStopped() { frameReady = false; failed = false }
                    override fun onFrame() { frameReady = true }
                    override fun onError(error: Exception) {
                        failed = true
                        L.w("LivePhoto", "playback failed: ${error.stackTraceToString()}")
                    }
                })
            },
            modifier = Modifier.fillMaxSize().zIndex(1f),
            onReset = null,
            onRelease = { it.close() },
        )
        if (failed) Text("实况播放失败",
            modifier = Modifier.align(Alignment.BottomCenter).zIndex(3f).padding(8.dp),
            style = MiuixTheme.textStyles.footnote1)
    }
}
