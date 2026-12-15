package com.garulf.overwatch.sync.lan

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager

private const val LEGACY_ALIAS = "overwatch-peer-v1"
private const val ALIAS = "overwatch-peer-v2"
private const val KEYSTORE = "AndroidKeyStore"

internal fun ByteArray.base64Id(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

private fun X509Certificate.peerId() =
    MessageDigest.getInstance("SHA-256").digest(publicKey.encoded).base64Id()

internal fun peerKeySpec(): KeyGenParameterSpec =
    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
        // Android TLS signs an already computed digest. The self-signed certificate uses SHA-256.
        .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
        .build()

internal fun peerKeyAlias(legacyId: String?, hasPeers: (String) -> Boolean): String =
    if (legacyId != null && hasPeers(legacyId)) LEGACY_ALIAS else ALIAS

internal fun loadIdentity(hasPeers: (String) -> Boolean): LanIdentity {
    val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    val legacy = store.getCertificate(LEGACY_ALIAS) as? X509Certificate
    val alias = peerKeyAlias(legacy?.peerId(), hasPeers)
    if (alias == ALIAS && !store.containsAlias(ALIAS)) {
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).apply {
            initialize(peerKeySpec())
            generateKeyPair()
        }
    }
    return LanIdentity(store.getCertificate(alias) as X509Certificate, store.getKey(alias, null) as PrivateKey)
}

internal class LanIdentity(private val certificate: X509Certificate, private val key: PrivateKey) : X509KeyManager {
    val id = certificate.peerId()

    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = aliases(keyType)
    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = aliases(keyType)
    private fun aliases(type: String?) = if (type == "EC") arrayOf(ALIAS) else null

    override fun chooseClientAlias(types: Array<out String>, issuers: Array<out Principal>?, socket: Socket?) =
        ALIAS.takeIf { "EC" in types }

    override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?) =
        aliases(type)?.firstOrNull()

    override fun getCertificateChain(alias: String?) = arrayOf(certificate).takeIf { alias == ALIAS }
    override fun getPrivateKey(alias: String?) = key.takeIf { alias == ALIAS }

    fun handshake(socket: Socket, client: Boolean, allowed: (String) -> Boolean): Pair<SSLSocket, String> {
        val trust = PeerTrust { candidate -> candidate != id && allowed(candidate) }
        val context = SSLContext.getInstance("TLS").apply { init(arrayOf(this@LanIdentity), arrayOf(trust), null) }
        val tls = context.socketFactory.createSocket(socket, socket.inetAddress.hostAddress, socket.port, true) as SSLSocket
        tls.useClientMode = client
        tls.enabledProtocols = arrayOf("TLSv1.3")
        if (!client) tls.needClientAuth = true
        tls.startHandshake()
        return tls to trust.verify(tls.session.peerCertificates.first() as X509Certificate)
    }
}

// TLS proves possession of the leaf key. Only the pairing handshake may admit a previously unseen pin.
private class PeerTrust(private val allowed: (String) -> Boolean) : X509TrustManager {
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        verify(chain?.firstOrNull())
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        verify(chain?.firstOrNull())
    }

    fun verify(leaf: X509Certificate?): String {
        val id = leaf?.peerId() ?: throw CertificateException("Missing peer identity")
        if (!allowed(id)) throw CertificateException("Unknown TV")
        return id
    }
}
