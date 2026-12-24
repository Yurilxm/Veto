package com.veto.app.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.veto.app.model.AppInfo

/** Fonte da lista de apps que podem ser bloqueados. */
fun interface InstalledAppsSource {
    fun load(): List<AppInfo>
}

/** Apps com ícone no launcher, menos os que o Veto nunca bloqueia. */
class InstalledApps(private val context: Context) : InstalledAppsSource {

    override fun load(): List<AppInfo> {
        val pm = context.packageManager
        val protectedApps = ProtectedApps(context).all()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName !in protectedApps }
            .map { AppInfo(it.packageName, pm.getApplicationLabel(it).toString(), loadIcon(pm, it.packageName)) }
            .sortedBy { it.label.lowercase() }
    }

    private fun loadIcon(pm: PackageManager, packageName: String): ImageBitmap? = try {
        pm.getApplicationIcon(packageName).toBitmap(ICON_PX, ICON_PX).asImageBitmap()
    } catch (e: PackageManager.NameNotFoundException) {
        null // desinstalado durante a listagem
    }

    private companion object {
        const val ICON_PX = 144
    }
}
