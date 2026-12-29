package com.veto.app.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BankAppsTest {
    @Test
    fun `reconhece por pacote ou pelo nome`() {
        assertTrue(BankApps.isBank("com.itau", "Itaú"))
        assertTrue(BankApps.isBank("com.bradesco", "Bradesco"))
        assertTrue(BankApps.isBank("com.itau.iti", "iti"))
        assertTrue(BankApps.isBank("com.desconhecido", "Banco Exemplo"))
        assertTrue(BankApps.isBank("com.desconhecido", "ExemploBank"))
    }

    @Test
    fun `outros apps nao recebem o aviso`() {
        assertFalse(BankApps.isBank("com.instagram.android", "Instagram"))
        assertFalse(BankApps.isBank("com.itautec", "Outro"))
    }
}
