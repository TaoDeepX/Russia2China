package com.translator.wechat.util

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class PreferenceManager(private val context: Context) {

    private val apiKeyKey = stringPreferencesKey("deepseek_api_key")
    private val whisperEndpointKey = stringPreferencesKey("whisper_endpoint")
    private val whisperApiKeyKey = stringPreferencesKey("whisper_api_key")
    private val whisperModelKey = stringPreferencesKey("whisper_model")

    val apiKeyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[apiKeyKey] ?: ""
    }

    val whisperEndpointFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[whisperEndpointKey] ?: DEFAULT_WHISPER_ENDPOINT
    }

    val whisperApiKeyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[whisperApiKeyKey] ?: ""
    }

    val whisperModelFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[whisperModelKey] ?: DEFAULT_WHISPER_MODEL
    }

    suspend fun getApiKey(): String {
        return apiKeyFlow.first()
    }

    suspend fun getWhisperEndpoint(): String {
        return whisperEndpointFlow.first().ifBlank { DEFAULT_WHISPER_ENDPOINT }
    }

    suspend fun getWhisperApiKey(): String {
        return whisperApiKeyFlow.first()
    }

    suspend fun getWhisperModel(): String {
        return whisperModelFlow.first().ifBlank { DEFAULT_WHISPER_MODEL }
    }

    suspend fun saveApiKey(key: String) {
        context.dataStore.edit { prefs ->
            prefs[apiKeyKey] = key
        }
    }

    suspend fun saveWhisperConfig(endpoint: String, apiKey: String, model: String) {
        context.dataStore.edit { prefs ->
            prefs[whisperEndpointKey] = endpoint
            prefs[whisperApiKeyKey] = apiKey
            prefs[whisperModelKey] = model
        }
    }

    companion object {
        const val DEFAULT_WHISPER_ENDPOINT = "https://api.siliconflow.cn/v1/audio/transcriptions"
        const val DEFAULT_WHISPER_MODEL = "FunAudioLLM/SenseVoiceSmall"
    }
}
