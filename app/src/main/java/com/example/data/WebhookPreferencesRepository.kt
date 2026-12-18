package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.webhookDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "karya_webhook_prefs"
)

data class WebhookSettings(
    val webhookUrl: String = "",
    val secretToken: String = ""
) {
    val isConfigured: Boolean
        get() = webhookUrl.trim().startsWith("https://") || webhookUrl.trim().startsWith("http://")
}

class WebhookPreferencesRepository(private val context: Context) {
    private object Keys {
        val WEBHOOK_URL = stringPreferencesKey("webhook_url")
        val SECRET_TOKEN = stringPreferencesKey("secret_token")
    }

    val settingsFlow: Flow<WebhookSettings> = context.applicationContext.webhookDataStore.data
        .map { prefs ->
            WebhookSettings(
                webhookUrl = prefs[Keys.WEBHOOK_URL].orEmpty(),
                secretToken = prefs[Keys.SECRET_TOKEN].orEmpty()
            )
        }

    suspend fun getSettings(): WebhookSettings = settingsFlow.first()

    suspend fun saveSettings(webhookUrl: String, secretToken: String) {
        context.applicationContext.webhookDataStore.edit { prefs ->
            prefs[Keys.WEBHOOK_URL] = webhookUrl.trim()
            prefs[Keys.SECRET_TOKEN] = secretToken.trim()
        }
    }
}
