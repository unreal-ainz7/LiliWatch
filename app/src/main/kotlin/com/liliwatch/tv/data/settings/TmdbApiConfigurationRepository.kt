package com.liliwatch.tv.data.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface TmdbApiKeyValidation {
    data object Valid : TmdbApiKeyValidation
    data object Empty : TmdbApiKeyValidation
    data object InvalidKey : TmdbApiKeyValidation
    data object RateLimited : TmdbApiKeyValidation
    data object NetworkFailure : TmdbApiKeyValidation
    data object ServiceUnavailable : TmdbApiKeyValidation
    data class HttpFailure(val statusCode: Int) : TmdbApiKeyValidation
}

sealed interface TmdbApiKeySaveResult {
    data object Saved : TmdbApiKeySaveResult
    data class Rejected(val validation: TmdbApiKeyValidation) : TmdbApiKeySaveResult
    data object StorageUnavailable : TmdbApiKeySaveResult
}

data class TmdbApiConfigurationState(
    val isLoaded: Boolean = false,
    val hasKey: Boolean = false,
    val storageUnavailable: Boolean = false,
)

interface TmdbApiKeyStorage {
    suspend fun read(): String?
    suspend fun write(apiKey: String)
    suspend fun clear()
}

fun interface TmdbApiKeyValidator {
    suspend fun validate(apiKey: String): TmdbApiKeyValidation
}

class TmdbApiConfigurationRepository(
    private val storage: TmdbApiKeyStorage,
    private val validator: TmdbApiKeyValidator,
) {
    private val initializationMutex = Mutex()
    private val mutationMutex = Mutex()
    private var initialized = false
    private val apiKey = MutableStateFlow<String?>(null)
    private val mutableState = MutableStateFlow(TmdbApiConfigurationState())

    val state: StateFlow<TmdbApiConfigurationState> = mutableState.asStateFlow()

    suspend fun initialize() {
        ensureInitialized()
    }

    suspend fun currentApiKey(): String? {
        ensureInitialized()
        return apiKey.value
    }

    suspend fun test(apiKey: String): TmdbApiKeyValidation {
        val candidate = apiKey.trim()
        if (candidate.isEmpty()) return TmdbApiKeyValidation.Empty
        return validator.validate(candidate)
    }

    suspend fun save(apiKeyDraft: String): TmdbApiKeySaveResult = mutationMutex.withLock {
        val candidate = apiKeyDraft.trim()
        if (candidate.isEmpty()) {
            return@withLock TmdbApiKeySaveResult.Rejected(TmdbApiKeyValidation.Empty)
        }

        when (val validation = validator.validate(candidate)) {
            TmdbApiKeyValidation.Valid -> Unit
            else -> return@withLock TmdbApiKeySaveResult.Rejected(validation)
        }

        ensureInitialized()
        if (mutableState.value.storageUnavailable) {
            return@withLock TmdbApiKeySaveResult.StorageUnavailable
        }

        try {
            storage.write(candidate)
        } catch (_: TmdbCredentialStorageException) {
            mutableState.value = mutableState.value.copy(storageUnavailable = true)
            return@withLock TmdbApiKeySaveResult.StorageUnavailable
        }
        apiKey.value = candidate
        mutableState.value = TmdbApiConfigurationState(isLoaded = true, hasKey = true)
        TmdbApiKeySaveResult.Saved
    }

    suspend fun clear(): Boolean = mutationMutex.withLock {
        ensureInitialized()
        if (mutableState.value.storageUnavailable) return@withLock false
        try {
            storage.clear()
        } catch (_: TmdbCredentialStorageException) {
            mutableState.value = mutableState.value.copy(storageUnavailable = true)
            return@withLock false
        }
        apiKey.value = null
        mutableState.value = TmdbApiConfigurationState(isLoaded = true)
        true
    }

    private suspend fun ensureInitialized() {
        if (initialized) return
        initializationMutex.withLock {
            if (initialized) return
            try {
                apiKey.value = storage.read()?.trim()?.takeIf(String::isNotEmpty)
                mutableState.value = TmdbApiConfigurationState(
                    isLoaded = true,
                    hasKey = apiKey.value != null,
                )
            } catch (_: TmdbCredentialStorageException) {
                apiKey.value = null
                mutableState.value = TmdbApiConfigurationState(
                    isLoaded = true,
                    storageUnavailable = true,
                )
            } finally {
                initialized = true
            }
        }
    }
}
