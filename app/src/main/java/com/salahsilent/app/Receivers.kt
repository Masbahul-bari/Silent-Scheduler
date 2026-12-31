package com.salahsilent.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires at each window start/end. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Engine.refresh(context)
}

/** Boot, app update, clock or time-zone change, exact-alarm permission change: re-plan. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Engine.refresh(context)
}

/** Notification buttons. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == END_NOW) Engine.endNow(context)
    }

    companion object {
        const val END_NOW = "com.salahsilent.app.END_NOW"
    }
}
