package com.taplus.enhance.hooks

import kotlin.math.abs

internal object DragGesture {
    fun isPull(dx: Float, dy: Float, density: Float) =
        abs(dx) > 28f * density && abs(dx) > abs(dy) * 1.3f
}
