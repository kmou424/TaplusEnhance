// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// Adapted from miuix v0.9.5-rc02 example/component/effect (OS3 phone preset).

package com.taplus.enhance.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.material.RuntimeShader
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

@Composable
internal fun AboutBackground(modifier: Modifier, playing: Boolean) {
    val surface = MiuixTheme.colorScheme.surface
    if (!isRuntimeShaderSupported()) {
        Canvas(modifier) { drawRect(surface) }
        return
    }
    val dark = isSystemInDarkTheme()
    val points = remember { floatArrayOf(0.8f, 0.2f, 1f, 0.8f, 0.9f, 1f, 0.2f, 0.9f, 1f, 0.2f, 0.2f, 1f) }
    val palettes = remember(dark) {
        if (dark) arrayOf(
            floatArrayOf(0.2f, 0.06f, 0.88f, 0.4f, 0.3f, 0.14f, 0.55f, 0.5f, 0f, 0.64f, 0.96f, 0.5f, 0.11f, 0.16f, 0.83f, 0.4f),
            floatArrayOf(0.07f, 0.15f, 0.79f, 0.5f, 0.62f, 0.21f, 0.67f, 0.5f, 0.06f, 0.25f, 0.84f, 0.5f, 0f, 0.2f, 0.78f, 0.5f),
            floatArrayOf(0.58f, 0.3f, 0.74f, 0.4f, 0.27f, 0.18f, 0.6f, 0.5f, 0.66f, 0.26f, 0.62f, 0.5f, 0.12f, 0.16f, 0.7f, 0.6f),
        ) else arrayOf(
            floatArrayOf(1f, 0.9f, 0.94f, 1f, 1f, 0.84f, 0.89f, 1f, 0.97f, 0.73f, 0.82f, 1f, 0.64f, 0.65f, 0.98f, 1f),
            floatArrayOf(0.58f, 0.74f, 1f, 1f, 1f, 0.9f, 0.93f, 1f, 0.74f, 0.76f, 1f, 1f, 0.97f, 0.77f, 0.84f, 1f),
            floatArrayOf(0.98f, 0.86f, 0.9f, 1f, 0.6f, 0.73f, 0.98f, 1f, 0.92f, 0.93f, 1f, 1f, 0.56f, 0.69f, 1f, 1f),
        )
    }
    val shader by produceState<RuntimeShader?>(null, dark) {
        value = withContext(Dispatchers.Default) {
            RuntimeShader(ABOUT_BACKGROUND_SHADER).apply {
                setFloatUniform("uTranslateY", 0f)
                setFloatUniform("uNoiseScale", 1.5f)
                setFloatUniform("uPointRadiusMulti", 1f)
                setFloatUniform("uAlphaMulti", 1f)
                setFloatUniform("uPoints", points)
                setFloatUniform("uLightOffset", if (dark) 0f else 0.1f)
                setFloatUniform("uSaturateOffset", if (dark) 0.17f else 0.2f)
            }
        }
    }
    val time = remember { mutableFloatStateOf(0f) }
    val colorStage = remember { Animatable(0f) }
    LaunchedEffect(playing, dark, shader) {
        if (!playing || shader == null) return@LaunchedEffect
        launch {
            var next = floor(colorStage.value) + 1f
            while (isActive) {
                delay(if (dark) 4000L else 2500L)
                colorStage.animateTo(next, spring(dampingRatio = 0.9f, stiffness = 35f))
                next += 1f
            }
        }
        val offset = time.floatValue
        val origin = withFrameNanos { it }
        var last = origin
        while (isActive) {
            val now = withFrameNanos { it }
            if (now - last < 1_000_000_000L / 60L) continue
            last = now
            time.floatValue = offset + (now - origin) / 1_000_000_000f
        }
    }
    val colors = remember { FloatArray(16) }
    val movingPoints = remember { FloatArray(8) }
    val bound = remember { FloatArray(4) }
    Canvas(modifier) {
        drawRect(surface)
        val activeShader = shader ?: return@Canvas
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val stage = colorStage.value
        val cycle = intArrayOf(1, 0, 1, 2)
        val start = palettes[cycle[stage.toInt().mod(4)]]
        val end = palettes[cycle[(stage.toInt() + 1).mod(4)]]
        val fraction = stage - stage.toInt()
        for (i in colors.indices) colors[i] = start[i] + (end[i] - start[i]) * fraction
        val animTime = time.floatValue
        val pointOffset = if (dark) 0.4f else 0.2f
        for (i in 0 until 4) {
            val x = points[i * 3] + sin(animTime + points[i * 3 + 1]) * pointOffset
            movingPoints[i * 2] = x
            movingPoints[i * 2 + 1] = points[i * 3 + 1] + cos(animTime + x) * pointOffset
        }
        bound[0] = 0f
        bound[2] = 1f
        if (size.width <= size.height) {
            bound[1] = 0.2f
            bound[3] = 0.8f
        } else {
            bound[3] = size.width / size.height
            bound[1] = 0.6f - bound[3] / 2f
        }
        activeShader.setFloatUniform("uResolution", size.width, size.height)
        activeShader.setFloatUniform("uBound", bound)
        activeShader.setFloatUniform("uColors", colors)
        activeShader.setFloatUniform("uAnimTime", animTime)
        activeShader.setFloatUniform("uPointsAnim", movingPoints)
        drawRect(activeShader.asBrush())
    }
}
