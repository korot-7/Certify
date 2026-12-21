package ru.certify.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import ru.certify.app.BuildConfig
import java.util.UUID

class SessionStore(context: Context) {
    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "certify_secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    var refreshToken: String?
        get() = prefs.getString("refresh_token", null)
        set(value) = prefs.edit().apply { if (value == null) remove("refresh_token") else putString("refresh_token", value) }.apply()

    var apiUrl: String
        get() = prefs.getString("api_url", null) ?: BuildConfig.DEFAULT_API_URL
        set(value) = prefs.edit().putString("api_url", value.trimEnd('/')).apply()

    val deviceToken: String
        get() = prefs.getString("device_token", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_token", it).apply()
        }
}
