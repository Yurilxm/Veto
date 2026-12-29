package com.veto.app.domain

/**
 * Reconhece apps de banco e carteira só para avisar o usuário: ao abrir, eles trocam de
 * tela sozinhos e passam por um instante na frente da tela de bloqueio. Não muda o bloqueio.
 */
object BankApps {
    private val PACKAGES = setOf(
        "br.com.bb.android",
        "br.com.gabba.Caixa",
        "br.com.intermedium",
        "br.com.uol.ps.myaccount",
        "com.c6bank.app",
        "com.mercadopago.wallet",
        "com.nu.production",
        "com.pay99.wallet",
        "com.picpay",
        "com.santander.app"
    )
    private val FAMILIES = listOf("com.itau", "com.bradesco")

    fun isBank(packageName: String, label: String): Boolean =
        packageName in PACKAGES ||
            FAMILIES.any { packageName == it || packageName.startsWith("$it.") } ||
            label.contains("banco", ignoreCase = true) ||
            label.contains("bank", ignoreCase = true)
}
