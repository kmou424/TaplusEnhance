package com.taplus.enhance.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.taplus.enhance.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class OpenSourceLicense(
    val name: String,
    @param:StringRes val description: Int,
    val license: String,
    val url: String,
)

// Main libraries and bundled OCR components, rather than the reference app's dependencies.
internal val openSourceLicenses = listOf(
    OpenSourceLicense("HyperMusicCover", R.string.about_license_hyper_music_cover, "AGPL-3.0", "https://github.com/zyl6932/HyperMusicCover"),
    OpenSourceLicense("HyperHalo", R.string.about_license_hyper_halo, "GPL-3.0", "https://github.com/SednaMi/HyperHalo"),
    OpenSourceLicense("HyperPortal", R.string.about_license_hyper_portal, "GPL-3.0", "https://github.com/Leaf-tk/HyperPortal"),
    OpenSourceLicense("miuix", R.string.about_license_miuix, "Apache-2.0", "https://github.com/compose-miuix-ui/miuix"),
    OpenSourceLicense("AndroidX / Jetpack Compose", R.string.about_license_androidx, "Apache-2.0", "https://developer.android.com/jetpack/androidx"),
    OpenSourceLicense("AndroidX Media3", R.string.about_license_media3, "Apache-2.0", "https://github.com/androidx/media"),
    OpenSourceLicense("Kotlin", R.string.about_license_kotlin, "Apache-2.0", "https://github.com/JetBrains/kotlin"),
    OpenSourceLicense("kotlinx.coroutines", R.string.about_license_coroutines, "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    OpenSourceLicense("libxposed API", R.string.about_license_libxposed, "Apache-2.0", "https://github.com/libxposed/api"),
    OpenSourceLicense("ZXing", R.string.about_license_zxing, "Apache-2.0", "https://github.com/zxing/zxing"),
    OpenSourceLicense("Lottie Android", R.string.about_license_lottie, "Apache-2.0", "https://github.com/airbnb/lottie-android"),
    OpenSourceLicense("AndroidAnimation", R.string.about_license_animation, "Apache-2.0", "https://github.com/penfeizhou/APNG4Android"),
    OpenSourceLicense("avif-coder", R.string.about_license_avif, "Apache-2.0 / BSD-3-Clause", "https://github.com/awxkee/avif-coder"),
    OpenSourceLicense("jxl-coder", R.string.about_license_jxl, "Apache-2.0 / BSD-3-Clause", "https://github.com/awxkee/jxl-coder"),
    OpenSourceLicense("ncnn", R.string.about_license_ncnn, "BSD-3-Clause", "https://github.com/Tencent/ncnn"),
    OpenSourceLicense("PaddleOCR", R.string.about_license_paddleocr, "Apache-2.0", "https://github.com/PaddlePaddle/PaddleOCR"),
)

@Composable
internal fun OpenSourceLicenseRow(entry: OpenSourceLicense, onOpenUrl: (String) -> Unit) {
    LicenseRow(entry.name, stringResource(entry.description), entry.license) { onOpenUrl(entry.url) }
}

@Composable
private fun LicenseRow(
    name: String,
    intro: String,
    license: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = intro,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            LicenseBadge(text = license)
        }
    }
}

/** 蓝色许可徽标（照搬 ArpCut 的 LicenseBadge） */
@Composable
private fun LicenseBadge(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF3482FF))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
        )
    }
}
