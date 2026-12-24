package com.veto.app.receiver

import android.content.Intent
import com.veto.app.receiver.PackageChangeReceiver.Companion.uninstalledPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PackageChangeReceiverTest {
    @Test
    fun desinstalarRemoveMasAtualizarNao() {
        assertEquals("com.a", uninstalledPackage(Intent.ACTION_PACKAGE_REMOVED, "com.a", isReplacing = false))
        assertNull(uninstalledPackage(Intent.ACTION_PACKAGE_REMOVED, "com.a", isReplacing = true))
    }

    @Test
    fun outrosAvisosSaoIgnorados() {
        assertNull(uninstalledPackage(Intent.ACTION_PACKAGE_ADDED, "com.a", isReplacing = false))
        assertNull(uninstalledPackage(Intent.ACTION_PACKAGE_REMOVED, null, isReplacing = false))
        assertNull(uninstalledPackage(null, "com.a", isReplacing = false))
    }
}
