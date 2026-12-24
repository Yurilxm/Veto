package com.veto.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.veto.app.R
import com.veto.app.model.LockType
import com.veto.app.ui.component.UnlockContent

@Composable
fun LockOverlayScreen(viewModel: LockOverlayViewModel, onDismiss: () -> Unit) {
    val config by viewModel.lockConfig.collectAsState()
    val unlocked by viewModel.unlocked.collectAsState()

    LaunchedEffect(unlocked) {
        if (unlocked) onDismiss()
    }

    UnlockContent(
        viewModel = viewModel,
        title = stringResource(R.string.lock_screen_title),
        subtitle = stringResource(
            if (config.lockType == LockType.NONE) R.string.lock_none_configured else R.string.lock_screen_message
        )
    )
}
