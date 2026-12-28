package com.taplus.enhance.ui

import android.app.Activity
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.navigationevent.OnBackInvokedOverlayInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner

/** The host Activity's AndroidX classes belong to a different ClassLoader. */
@Composable
internal fun AboutNavigation(activity: Activity, content: @Composable () -> Unit) {
    val owner = rememberNavigationEventDispatcherOwner(parent = null)
    val dispatcher = owner.navigationEventDispatcher
    DisposableEffect(activity, dispatcher) {
        val input = if (Build.VERSION.SDK_INT >= 33) {
            OnBackInvokedOverlayInput(activity.onBackInvokedDispatcher).also(dispatcher::addInput)
        } else null
        onDispose { if (input != null) dispatcher.removeInput(input) }
    }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner, content = content)
}
