package com.liliwatch.tv.data.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class TmdbCredentialStorageException(cause: Throwable) : Exception(
    "Secure TMDB credential storage is unavailable.",
    cause,
)

class EncryptedTmdbApiKeyStorage(context: Context) : TmdbApiKeyStorage {
    private val credentialFile = File(context.noBackupFilesDir, CREDENTIAL_FILE)
    private val atomicFile = AtomicFile(credentialFile)
    private val cipher = AesGcmCredentialCipher(::getOrCreateKey)

    override suspend fun read(): String? = withContext(Dispatchers.IO) {
        if (!credentialFile.exists() && !File("${credentialFile.path}.bak").exists()) {
            return@withContext null
        }
        try {
            atomicFile.openRead().use { input ->
                cipher.decrypt(input.readBytes()).toString(Charsets.UTF_8)
            }
        } catch (error: GeneralSecurityException) {
            throw TmdbCredentialStorageException(error)
        } catch (error: IOException) {
            throw TmdbCredentialStorageException(error)
        }
    }

    override suspend fun write(apiKey: String) = withContext(Dispatchers.IO) {
        var stream: java.io.FileOutputStream? = null
        try {
            stream = atomicFile.startWrite()
            stream.write(cipher.encrypt(apiKey.toByteArray(Charsets.UTF_8)))
            atomicFile.finishWrite(stream)
        } catch (error: GeneralSecurityException) {
            stream?.let(atomicFile::failWrite)
            throw TmdbCredentialStorageException(error)
        } catch (error: IOException) {
            stream?.let(atomicFile::failWrite)
            throw TmdbCredentialStorageException(error)
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        try {
            atomicFile.delete()
            val keyStore = loadKeyStore()
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        } catch (error: GeneralSecurityException) {
            throw TmdbCredentialStorageException(error)
        } catch (error: IOException) {
            throw TmdbCredentialStorageException(error)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = loadKeyStore()
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEY_STORE,
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun loadKeyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "liliwatch.tmdb.api-key"
        const val CREDENTIAL_FILE = "tmdb-api-key.enc"
    }
}

internal class AesGcmCredentialCipher(
    private val key: () -> SecretKey,
) {
    fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ciphertext = cipher.doFinal(plaintext)
        val iv = cipher.iv
        return ByteBuffer.allocate(Int.SIZE_BYTES + iv.size + ciphertext.size)
            .putInt(iv.size)
            .put(iv)
            .put(ciphertext)
            .array()
    }

    fun decrypt(encrypted: ByteArray): ByteArray {
        if (encrypted.size <= Int.SIZE_BYTES + GCM_IV_LENGTH_BYTES) {
            throw GeneralSecurityException("Encrypted TMDB credential is malformed.")
        }
        val buffer = ByteBuffer.wrap(encrypted)
        val ivLength = buffer.int
        if (ivLength != GCM_IV_LENGTH_BYTES || buffer.remaining() <= ivLength) {
            throw GeneralSecurityException("Encrypted TMDB credential is malformed.")
        }
        val iv = ByteArray(ivLength)
        buffer.get(iv)
        val ciphertext = ByteArray(buffer.remaining())
        buffer.get(ciphertext)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH_BYTES = 12
        const val GCM_TAG_LENGTH_BITS = 128
    }
}
