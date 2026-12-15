package com.garulf.overwatch.sync.lan

import android.app.Application
import android.security.keystore.KeyProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LanIdentityTest {
    @Test
    fun keyCanSignBothTheCertificateAndTheTlsHandshakeDigest() {
        val spec = peerKeySpec()
        assertEquals(KeyProperties.PURPOSE_SIGN, spec.purposes and KeyProperties.PURPOSE_SIGN)
        assertEquals(setOf(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE), spec.digests.toSet())
    }

    @Test
    fun freshAndPreviouslyFailedPairingsUseTheNewKey() {
        val current = peerKeySpec().keystoreAlias
        assertNotEquals("overwatch-peer-v1", current)
        assertEquals(current, peerKeyAlias(null) { error("No previous key") })
        assertEquals(current, peerKeyAlias("old") { false })
        assertEquals(current, peerKeyAlias("old") { it == "new" })
    }

    @Test
    fun keepsTheIdentityTrustedByExistingPeers() {
        assertEquals("overwatch-peer-v1", peerKeyAlias("old") { it == "old" })
    }
}
