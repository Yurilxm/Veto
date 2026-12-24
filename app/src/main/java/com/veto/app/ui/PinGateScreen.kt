package com.veto.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.veto.app.R
import com.veto.app.ui.component.UnlockContent

/** Trava do próprio Veto. Quem a exibe observa `viewModel.unlocked`. */
@Composable
fun PinGateScreen(viewModel: PinGateViewModel, onCancel: (() -> Unit)? = null) {
    UnlockContent(
        viewModel = viewModel,
        title = stringResource(R.string.pin_gate_title),
        subtitle = stringResource(R.string.pin_gate_subtitle),
        onCancel = onCancel
    )
}
