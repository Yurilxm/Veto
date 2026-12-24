package com.veto.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.veto.app.VetoApplication
import com.veto.app.ui.theme.Theme

/**
 * Tela de bloqueio, aberta pelo AppMonitorService sobre um app bloqueado.
 * É singleTask: bloquear de novo com ela aberta só a traz para a frente.
 */
class LockOverlayActivity : ComponentActivity() {

    private var lockedPackage by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        lockedPackage = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()

        // Voltar não dispensa o bloqueio: leva para a tela inicial
        onBackPressedDispatcher.addCallback(this) {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            finish()
        }

        val app = application as VetoApplication
        setContent {
            Theme {
                val target = lockedPackage
                val viewModel: LockOverlayViewModel = viewModel(
                    key = target,
                    factory = viewModelFactory {
                        initializer { LockOverlayViewModel(app.repository, target, app.clock) }
                    }
                )
                LockOverlayScreen(viewModel = viewModel, onDismiss = ::finish)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lockedPackage = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
    }

    companion object {
        private const val EXTRA_PACKAGE_NAME = "package_name"

        fun intent(context: Context, packageName: String): Intent =
            Intent(context, LockOverlayActivity::class.java)
                .putExtra(EXTRA_PACKAGE_NAME, packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
