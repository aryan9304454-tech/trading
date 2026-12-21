package com.lisatradeai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class StopCaptureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        context.stopService(Intent(context, CaptureService::class.java))
    }
}
