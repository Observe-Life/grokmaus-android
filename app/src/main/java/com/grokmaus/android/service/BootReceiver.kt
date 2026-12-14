package com.grokmaus.android.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.grokmaus.android.MausApplication

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val app = context.applicationContext as MausApplication
            val hasRealConn = app.store.loadConnections().any { !it.isDemo }
            if (hasRealConn && app.store.isKeepAliveEnabled()) {
                MausKeepAliveService.startIfNeeded(context)
            }
        }
    }
}
