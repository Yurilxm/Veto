package com.veto.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.veto.app.data.VetoRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PackageChangeReceiver : BroadcastReceiver() {
    companion object {
        const val TAG = "VetoPackageReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val packageName = intent.data?.schemeSpecificPart

        if (packageName == null || packageName == "com.veto.app") return

        when (action) {
            Intent.ACTION_PACKAGE_REMOVED -> {
                Log.i(TAG, "Package removed: $packageName")
                removeFromBlockedList(context, packageName)
            }
            Intent.ACTION_PACKAGE_REPLACED -> {
                Log.i(TAG, "Package replaced: $packageName")
            }
            Intent.ACTION_PACKAGE_ADDED -> {
                Log.i(TAG, "Package added: $packageName")
            }
        }
    }

    private fun removeFromBlockedList(context: Context, packageName: String) {
        val repository = VetoRepository(context)
        CoroutineScope(Dispatchers.IO).launch {
            val blockedApps = repository.getBlockedApps()
            if (packageName in blockedApps) {
                val updated = blockedApps - packageName
                repository.saveBlockedApps(updated)
            }
        }
    }
}