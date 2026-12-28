package com.taplus.enhance.popup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * UI 与 Hook 之间的单一数据总线：
 * PopupHook 更新 [model]，ComposeView 里的 RecognitionSheet 直接观察它；
 * UI 动作经由 [onUiAction] 送回 PopupHook 执行宿主接口。
 */
object SheetBus {
    var model by mutableStateOf(SheetModel())
    var onUiAction: (String) -> Unit = {}
}
