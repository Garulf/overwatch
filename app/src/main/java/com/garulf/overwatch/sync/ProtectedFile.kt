package com.garulf.overwatch.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val STORE = "AndroidKeyStore"
private const val ALIAS = "overwatch.paired-tvs.v1"

internal object DeviceKey {
    private val key by lazy {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        store.getKey(ALIAS, null) as? SecretKey ?: KeyGenerator.getInstance("AES", STORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    fun get(): SecretKey = key
}

internal class SealedValue(private val name: String, private val key: () -> SecretKey = DeviceKey::get) {
    fun seal(value: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(name.toByteArray(UTF_8))
        check(cipher.iv.size == 12)
        return cipher.iv + cipher.doFinal(value.toByteArray(UTF_8))
    }

    fun open(bytes: ByteArray): String {
        require(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(name.toByteArray(UTF_8))
        return cipher.doFinal(bytes, 12, bytes.size - 12).toString(UTF_8)
    }
}

internal class ProtectedFile(context: Context, name: String) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "peers/$name"))
    private val codec = SealedValue("file:$name")

    @Synchronized
    fun read(): String? {
        if (!file.baseFile.exists()) return null
        return codec.open(file.readFully())
    }

    @Synchronized
    fun write(value: String) {
        val bytes = codec.seal(value)
        file.baseFile.parentFile?.mkdirs()
        val output = file.startWrite()
        try {
            output.write(bytes)
            file.finishWrite(output)
        } catch (error: Throwable) {
            file.failWrite(output)
            throw error
        }
    }
}
