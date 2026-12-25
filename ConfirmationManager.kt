package com.example.voicecontrol

import android.os.Handler
import android.os.Looper

sealed class PendingAction {
    data class PlaceCall(val phoneOrName: String) : PendingAction()
    data class SendSms(val recipient: String, val message: String) : PendingAction()
    data class HighRiskScreenAction(val summary: String, val action: CommandParser.Action) : PendingAction()
}

class ConfirmationManager(private val timeoutMs: Long = 15_000L) {

    private val handler = Handler(Looper.getMainLooper())
    private var current: PendingAction? = null
    private var onExpire: (() -> Unit)? = null
    private val expireRunnable = Runnable {
        current = null
        onExpire?.invoke()
    }

    fun request(action: PendingAction, onExpire: () -> Unit): String {
        handler.removeCallbacks(expireRunnable)
        current = action
        this.onExpire = onExpire
        handler.postDelayed(expireRunnable, timeoutMs)
        return when (action) {
            is PendingAction.PlaceCall -> "Confirm call to ${action.phoneOrName}. Say yes or no."
            is PendingAction.SendSms -> "Confirm message to ${action.recipient}: ${action.message}. Say yes or no."
            is PendingAction.HighRiskScreenAction -> "Confirm ${action.summary}. Say yes or no."
        }
    }

    fun hasPending(): Boolean = current != null

    fun consumeConfirmed(): PendingAction? {
        handler.removeCallbacks(expireRunnable)
        val action = current
        current = null
        return action
    }

    fun cancel(): Boolean {
        handler.removeCallbacks(expireRunnable)
        val hadPending = current != null
        current = null
        return hadPending
    }
}
