package com.veto.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import com.veto.app.VetoApplication
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Tira da lista os apps desinstalados. É registrado pelo AppMonitorService, e
 * não no manifest, porque o Android 8+ não entrega esses avisos a receivers do
 * manifest.
 */
class PackageChangeReceiver(private val onPackagesChanged: () -> Unit) : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        onPackagesChanged()
        val packageName = uninstalledPackage(
            action = intent.action,
            packageName = intent.data?.schemeSpecificPart,
            isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        ) ?: return
        val repository = (context.applicationContext as VetoApplication).repository
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                repository.removeBlockedApp(packageName)
            } catch (e: IOException) {
                Log.e(TAG, "Falha ao remover da lista um app desinstalado", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val TAG = "VetoPackageReceiver"

        val FILTER: IntentFilter
            get() = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }

        /**
         * O pacote desinstalado, ou null. Atualizar um app também emite
         * PACKAGE_REMOVED (com [isReplacing]) e não pode desbloqueá-lo.
         */
        fun uninstalledPackage(action: String?, packageName: String?, isReplacing: Boolean): String? =
            packageName?.takeIf { action == Intent.ACTION_PACKAGE_REMOVED && !isReplacing }
    }
}
