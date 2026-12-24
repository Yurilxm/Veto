package com.veto.app.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import com.veto.app.domain.BlockDecision

/**
 * Apps que o Veto nunca bloqueia neste aparelho: bloquear o discador impediria
 * ligações de emergência; bloquear o launcher ou o teclado prenderia o usuário.
 */
class ProtectedApps(private val context: Context) {

    fun keyboards(): Set<String> =
        context.getSystemService(InputMethodManager::class.java)
            ?.enabledInputMethodList.orEmpty()
            .mapTo(mutableSetOf()) { it.packageName }

    fun homes(): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
            .mapTo(mutableSetOf()) { it.activityInfo.packageName }
    }

    fun all(): Set<String> = buildSet {
        addAll(BlockDecision.APPS_PROTEGIDOS)
        add(context.packageName)
        addAll(keyboards())
        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let(::add)
        addAll(homes())
    }
}
