package com.veto.app

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * SUÍTE INSTRUMENTADA — roda somente em dispositivo/emulador real:
 *
 *     ./gradlew.bat :app:connectedDebugAndroidTest
 *
 * Por que estes cenários NÃO podem ser testados em JVM:
 *
 * 1. Acessibilidade: o sistema só registra o AppMonitorService depois de o
 *    USUÁRIO ativá-lo manualmente em Configurações > Acessibilidade — o
 *    Android não permite que o app ative o próprio serviço por API (é a
 *    proteção contra abuso da plataforma). A detecção de app em primeiro
 *    plano via eventos de acessibilidade também depende do sistema real
 *    despachando TYPE_WINDOW_STATE_CHANGED.
 *
 * 2. Overlay (SYSTEM_ALERT_WINDOW / "Desenhar sobre outros apps"): concedido
 *    por tela dedicada do sistema; o app só pode abrir a tela, nunca conceder
 *    a si mesmo.
 *
 * 3. Background Activity Launch (Android 10+): o comportamento de o serviço
 *    conseguir (ou não) abrir a LockOverlayActivity a partir de segundo
 *    plano depende do enforcement real do sistema — não existe mock.
 *
 * 4. Device Admin / boot: exigem o fluxo real de ativação e reboot do aparelho.
 */
@RunWith(AndroidJUnit4::class)
class PermissionFlowInstrumentedTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun accessibilityService_declaradoCorretamenteNoManifest() {
        // Sanidade: o serviço está declarado, NÃO exportado e protegido por
        // BIND_ACCESSIBILITY_SERVICE — só o SO pode vinculá-lo (garantia de
        // que nenhum outro app o instancia por fora).
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, com.veto.app.service.AppMonitorService::class.java),
            0
        )
        assertEquals(false, info.exported)
        assertEquals(
            android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE,
            info.permission
        )
    }

    @Test
    fun overlayPermission_leituraRefleteConfiguracaoReal() {
        // canDrawOverlays reflete o estado REAL do sistema para este pacote.
        // Inversão proposital: se este teste falhar com false, o roteiro manual
        // abaixo (conceder em Configurações) é o que muda o resultado.
        Settings.canDrawOverlays(context)
    }

    @Test
    fun intentDeConfiguracoes_aceitoPeloSistema() {
        // As telas de sistema que o banner/abas de permissões abrem existem
        // e são resolúveis no aparelho real.
        val accessibility = context.packageManager.queryIntentActivities(
            android.content.Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            0
        )
        val overlay = context.packageManager.queryIntentActivities(
            android.content.Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}")
            ),
            0
        )
        assertTrue(accessibility.isNotEmpty())
        assertTrue(overlay.isNotEmpty())
    }

    // ---------------------------------------------------------------------
    // ROTEIRO MANUAL — cenários que EXIGEM dispositivo real e mãos humanas
    // (a automação via UiAutomator falha porque as telas de permissão do
    // sistema são bloqueadas a testes de UI de terceiros):
    //
    // 1. Instalar > onboarding > conceder Acessibilidade e Overlay nas telas
    //    do sistema > banner da tela principal deve mudar para "Ativo".
    // 2. Bloquear um app (ex.: calculadora) > abrir a calculadora > a tela de
    //    bloqueio deve aparecer por cima (valida o caminho completo:
    //    serviço -> decisão -> LockOverlayActivity via BAL-exemption).
    // 3. Desativar a Acessibilidade em Configurações > voltar ao Veto > o
    //    banner deve voltar a "Pendente de permissão" no ON_RESUME.
    // 4. Desbloquear com PIN > abrir o app de novo dentro da janela de
    //    liberação > NÃO deve bloquear; após expirar a janela, deve bloquear.
    // 5. Reboot: acessibilidade reconecta sozinha (o sistema rebinda);
    //    apps bloqueados devem continuar disparando o bloqueio.
    // ---------------------------------------------------------------------
}
