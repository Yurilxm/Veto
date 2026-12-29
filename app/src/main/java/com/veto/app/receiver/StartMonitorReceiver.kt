package com.veto.app.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.veto.app.VetoApplication

/**
 * Religa o monitor por acesso ao uso depois de reiniciar o aparelho ou atualizar o Veto, e
 * confere de tempos em tempos se ele continua de pé: ao encerrar o Veto por falta de memória,
 * o Android pode levar horas para religar o serviço sozinho.
 * O serviço de acessibilidade não precisa disso: o próprio sistema o reconecta.
 */
class StartMonitorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as VetoApplication
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> app.syncUsageMonitor()
            ACTION_CHECK -> if (!app.monitorHealth.running.value) app.syncUsageMonitor()
        }
    }

    companion object {
        const val ACTION_CHECK = "com.veto.app.CHECK_MONITOR"
        private const val CHECK_INTERVAL_MS = 5 * 60_000L

        /**
         * Agenda ou cancela a conferência. O alarme não acorda o aparelho: com a tela apagada
         * ninguém abre apps, e o alarme vencido dispara assim que ele acorda.
         */
        fun schedule(context: Context, enabled: Boolean) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val check = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, StartMonitorReceiver::class.java).setAction(ACTION_CHECK),
                PendingIntent.FLAG_IMMUTABLE
            )
            if (!enabled) {
                alarms.cancel(check)
                return
            }
            alarms.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + CHECK_INTERVAL_MS,
                CHECK_INTERVAL_MS,
                check
            )
        }
    }
}
