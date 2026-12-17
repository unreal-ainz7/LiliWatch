package com.liliwatch.tv.data.settings

import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbApiConfigurationRepositoryTest {
    @Test
    fun invalidKeyDoesNotReplacePreviouslySavedKey() = kotlinx.coroutines.test.runTest {
        val storage = MemoryTmdbKeyStorage("working-key")
        val repository = TmdbApiConfigurationRepository(
            storage = storage,
            validator = TmdbApiKeyValidator { TmdbApiKeyValidation.InvalidKey },
        )
        repository.initialize()

        assertEquals(
            TmdbApiKeySaveResult.Rejected(TmdbApiKeyValidation.InvalidKey),
            repository.save("invalid-key"),
        )
        assertEquals("working-key", storage.savedKey)
        assertEquals("working-key", repository.currentApiKey())
    }

    @Test
    fun successfulSaveUpdatesRuntimeKeyAndStorage() = kotlinx.coroutines.test.runTest {
        val storage = MemoryTmdbKeyStorage()
        val repository = TmdbApiConfigurationRepository(
            storage = storage,
            validator = TmdbApiKeyValidator { TmdbApiKeyValidation.Valid },
        )
        repository.initialize()

        assertEquals(TmdbApiKeySaveResult.Saved, repository.save("  new-key  "))
        assertEquals("new-key", storage.savedKey)
        assertEquals("new-key", repository.currentApiKey())
        assertEquals(true, repository.state.value.hasKey)
    }

    @Test
    fun clearRemovesPersistedAndRuntimeKey() = kotlinx.coroutines.test.runTest {
        val storage = MemoryTmdbKeyStorage("saved-key")
        val repository = TmdbApiConfigurationRepository(
            storage = storage,
            validator = TmdbApiKeyValidator { TmdbApiKeyValidation.Valid },
        )
        repository.initialize()

        assertEquals(true, repository.clear())
        assertNull(storage.savedKey)
        assertNull(repository.currentApiKey())
        assertEquals(false, repository.state.value.hasKey)
    }

    @Test
    fun blankKeyDoesNotCallValidator() = kotlinx.coroutines.test.runTest {
        var validationCount = 0
        val repository = TmdbApiConfigurationRepository(
            storage = MemoryTmdbKeyStorage(),
            validator = TmdbApiKeyValidator {
                validationCount++
                TmdbApiKeyValidation.Valid
            },
        )

        assertEquals(TmdbApiKeyValidation.Empty, repository.test("  "))
        assertEquals(0, validationCount)
    }

    @Test
    fun aesGcmCipherRoundTripsAndDoesNotStorePlaintext() {
        val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        val cipher = AesGcmCredentialCipher { key }
        val secret = "tmdb-user-key".toByteArray(Charsets.UTF_8)

        val first = cipher.encrypt(secret)
        val second = cipher.encrypt(secret)

        assertArrayEquals(secret, cipher.decrypt(first))
        assertFalse(first.contentEquals(second))
        assertFalse(first.toString(Charsets.ISO_8859_1).contains("tmdb-user-key"))
    }

    private class MemoryTmdbKeyStorage(initialKey: String? = null) : TmdbApiKeyStorage {
        var savedKey: String? = initialKey

        override suspend fun read(): String? = savedKey

        override suspend fun write(apiKey: String) {
            savedKey = apiKey
        }

        override suspend fun clear() {
            savedKey = null
        }
    }
}
