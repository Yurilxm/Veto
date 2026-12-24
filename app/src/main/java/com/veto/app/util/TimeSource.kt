package com.veto.app.util

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/** Relógio injetável: a produção usa [TrustedClock]; os testes controlam o tempo. */
interface TimeSource {
    fun currentTimeMillis(): Long
}

/** Relógio do sistema. Muda se o usuário alterar a hora do aparelho. */
object RealTimeSource : TimeSource {
    override fun currentTimeMillis(): Long = System.currentTimeMillis()
}

/**
 * Relógio que ignora mudanças de hora feitas pelo usuário: fixa uma âncora no
 * primeiro uso após cada boot e avança com o tempo monotônico do sistema.
 *
 * Sem isso, adiantar a hora encerrava a espera por tentativas erradas e
 * atrasá-la prolongava a liberação de um app. A âncora é refeita a cada boot,
 * então mudar a hora E reiniciar o aparelho ainda tem efeito.
 */
class TrustedClock(
    private val bootId: Int,
    private val elapsed: () -> Long,
    private val wall: () -> Long,
    loadAnchor: () -> Pair<Int, Long>?,
    saveAnchor: (bootId: Int, anchor: Long) -> Unit
) : TimeSource {

    private val anchor: Long = loadAnchor()
        ?.takeIf { (savedBoot, _) -> savedBoot == bootId }
        ?.second
        ?: (wall() - elapsed()).also { saveAnchor(bootId, it) }

    override fun currentTimeMillis(): Long = anchor + elapsed()

    companion object {
        private const val PREFS = "veto_clock"
        private const val KEY_BOOT = "boot"
        private const val KEY_ANCHOR = "anchor"

        fun create(context: Context): TrustedClock {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return TrustedClock(
                bootId = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
                elapsed = SystemClock::elapsedRealtime,
                wall = System::currentTimeMillis,
                loadAnchor = {
                    if (prefs.contains(KEY_ANCHOR)) {
                        prefs.getInt(KEY_BOOT, -1) to prefs.getLong(KEY_ANCHOR, 0)
                    } else {
                        null
                    }
                },
                saveAnchor = { boot, anchor ->
                    prefs.edit().putInt(KEY_BOOT, boot).putLong(KEY_ANCHOR, anchor).apply()
                }
            )
        }
    }
}
