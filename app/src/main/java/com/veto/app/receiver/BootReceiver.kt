package com.veto.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    companion object {
        const val TAG = "VetoBootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Não iniciar o serviço manualmente: AppMonitorService é um
            // AccessibilityService — o próprio SISTEMA o religa sozinho após o
            // boot (se o usuário o habilitou). Chamar startForegroundService()
            // aqui era um crash garantido: se a acessibilidade estivesse
            // desligada, o serviço nunca chamaria startForeground() e o Android
            // lançava ForegroundServiceDidNotStartInTimeException ~5s depois.
            Log.i(TAG, "Boot completed — accessibility service will be rebound by the system")
        }
    }
}
