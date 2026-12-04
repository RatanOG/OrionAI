package com.example.media

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.orionLocalPrefs by preferencesDataStore(name = "orion_local_provider_prefs")

data class CustomImageProviderConfig(
    val endpointUrl: String = "",
    val apiKey: String = "",
    val modelName: String = "",
    val enabled: Boolean = false
) {
    val isConfigured: Boolean
        get() = endpointUrl.trim().startsWith("http://") || endpointUrl.trim().startsWith("https://")

    val isActive: Boolean
        get() = enabled && isConfigured
}

object LocalProviderPrefs {
    private val KEY_IMAGE_ENDPOINT = stringPreferencesKey("custom_image_endpoint_url")
    private val KEY_IMAGE_API_KEY = stringPreferencesKey("custom_image_api_key")
    private val KEY_IMAGE_MODEL = stringPreferencesKey("custom_image_model_name")
    private val KEY_IMAGE_ENABLED = booleanPreferencesKey("custom_image_enabled")

    fun observeImageProviderConfig(context: Context): Flow<CustomImageProviderConfig> =
        context.applicationContext.orionLocalPrefs.data.map { prefs ->
            CustomImageProviderConfig(
                endpointUrl = prefs[KEY_IMAGE_ENDPOINT].orEmpty(),
                apiKey = prefs[KEY_IMAGE_API_KEY].orEmpty(),
                modelName = prefs[KEY_IMAGE_MODEL].orEmpty(),
                enabled = prefs[KEY_IMAGE_ENABLED] ?: false
            )
        }

    suspend fun getImageProviderConfig(context: Context): CustomImageProviderConfig =
        observeImageProviderConfig(context).first()

    suspend fun saveImageProviderConfig(
        context: Context,
        endpointUrl: String,
        apiKey: String,
        modelName: String,
        enabled: Boolean
    ) {
        context.applicationContext.orionLocalPrefs.edit { prefs ->
            prefs[KEY_IMAGE_ENDPOINT] = endpointUrl.trim()
            prefs[KEY_IMAGE_API_KEY] = apiKey.trim()
            prefs[KEY_IMAGE_MODEL] = modelName.trim()
            prefs[KEY_IMAGE_ENABLED] = enabled
        }
    }
}
