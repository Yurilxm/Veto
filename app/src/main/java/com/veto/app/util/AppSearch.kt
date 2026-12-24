package com.veto.app.util

import com.veto.app.model.AppInfo
import java.text.Normalizer

/** Busca de apps por nome ou pacote, sem diferenciar maiúsculas nem acentos. */
object AppSearch {
    private val ACCENTS = Regex("[\\p{InCombiningDiacriticalMarks}]")

    fun filter(apps: List<AppInfo>, query: String): List<AppInfo> {
        val wanted = normalize(query.trim())
        if (wanted.isEmpty()) return apps
        return apps.filter { wanted in normalize(it.label) || wanted in normalize(it.packageName) }
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")
}
