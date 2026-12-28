package com.taplus.enhance.hooks

import android.os.Bundle
import android.os.Handler
import android.os.Parcel
import android.os.ResultReceiver
import android.view.MotionEvent

/** One reply channel per press. Neither the touch stream nor the captured data is broadcast. */
internal class DragPointer(private val input: Handler, private var x: Float, private var y: Float) {
    companion object {
        const val EXTRA = "taplus_drag_pointer"

        // Both the host and system_server unmarshal extras without the module loader.
        // Send a framework ResultReceiver, keeping the anonymous callback local.
        fun endpoint(callback: ResultReceiver): ResultReceiver {
            val parcel = Parcel.obtain()
            return try {
                callback.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                ResultReceiver.CREATOR.createFromParcel(parcel)
            } finally {
                parcel.recycle()
            }
        }
    }

    private var client: ResultReceiver? = null
    private var active = false
    private var finished = false
    private val frame = Runnable { emit(MotionEvent.ACTION_MOVE) }
    val connection = endpoint(object : ResultReceiver(input) {
        override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
            val receiver = resultData?.getParcelable(EXTRA, ResultReceiver::class.java) ?: return
            if (finished || client != null) {
                receiver.send(MotionEvent.ACTION_CANCEL, null)
                return
            }
            client = receiver
            if (active) emit(MotionEvent.ACTION_MOVE)
        }
    })

    // The first MOVE authorizes presentation, even if the finger is still stationary.
    fun activate() {
        active = true
        emit(MotionEvent.ACTION_MOVE)
    }

    fun update(action: Int, rawX: Float, rawY: Float) {
        if (finished) return
        x = rawX
        y = rawY
        if (action == MotionEvent.ACTION_MOVE) {
            if (client != null && !input.hasCallbacks(frame)) input.postDelayed(frame, 8L)
        } else {
            finished = true
            input.removeCallbacks(frame)
            emit(action)
            client = null
        }
    }

    private fun emit(action: Int) {
        client?.send(action, Bundle().apply { putFloat("x", x); putFloat("y", y) })
    }
}
