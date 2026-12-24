package com.veto.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.veto.app.VetoApplication

/**
 * Religa o monitor por acesso ao uso depois de reiniciar o aparelho ou atualizar o Veto.
 * O serviço de acessibilidade não precisa disso: o próprio sistema o reconecta.
 */
class StartMonitorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            (context.applicationContext as VetoApplication).syncUsageMonitor()
        }
    }
}
