package com.phonedoctor.plus.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "pd_session")

data class SessionState(
    val token: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val serverUrl: String = DEFAULT_SERVER,
    val onboarded: Boolean = false,
) {
    val signedIn: Boolean get() = !token.isNullOrBlank()

    companion object {
        const val DEFAULT_SERVER = "http://192.168.31.177:8080"
    }
}

object Session {
    private val KEY_TOKEN = stringPreferencesKey("token_enc")
    private val KEY_PHONE = stringPreferencesKey("phone_enc")
    private val KEY_EMAIL = stringPreferencesKey("email_enc")
    private val KEY_SERVER = stringPreferencesKey("server")
    private val KEY_ONBOARDED = androidx.datastore.preferences.core.booleanPreferencesKey("onboarded")

    fun flow(context: Context): Flow<SessionState> = context.dataStore.data.map { p ->
        SessionState(
            token = SecureStore.decrypt(p[KEY_TOKEN]),
            phone = SecureStore.decrypt(p[KEY_PHONE]),
            email = SecureStore.decrypt(p[KEY_EMAIL]),
            serverUrl = p[KEY_SERVER] ?: SessionState.DEFAULT_SERVER,
            onboarded = p[KEY_ONBOARDED] ?: false,
        )
    }

    suspend fun current(context: Context): SessionState = flow(context).first()

    suspend fun saveAuth(context: Context, token: String, phone: String, email: String? = null): Boolean {
        val encToken = SecureStore.encrypt(token) ?: return false
        val encPhone = SecureStore.encrypt(phone) ?: return false
        val encEmail = email?.let { SecureStore.encrypt(it) ?: return false }
        context.dataStore.edit {
            it[KEY_TOKEN] = encToken
            it[KEY_PHONE] = encPhone
            if (encEmail != null) it[KEY_EMAIL] = encEmail else it.remove(KEY_EMAIL)
        }
        return true
    }

    suspend fun markOnboarded(context: Context) {
        context.dataStore.edit { it[KEY_ONBOARDED] = true }
    }

    suspend fun saveServer(context: Context, url: String) {
        context.dataStore.edit { it[KEY_SERVER] = url.trim().trimEnd('/') }
    }

    suspend fun signOut(context: Context) {
        context.dataStore.edit {
            it.remove(KEY_TOKEN)
            it.remove(KEY_PHONE)
            it.remove(KEY_EMAIL)
        }
    }
}
