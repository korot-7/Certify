package ru.certify.app.ui

import kotlinx.coroutines.flow.MutableStateFlow
import ru.certify.app.data.ApiClient
import ru.certify.app.data.ApiException
import ru.certify.app.data.Me
import ru.certify.app.data.SessionStore

class AppState(val store: SessionStore, val api: ApiClient) {
    val me = MutableStateFlow<Me?>(null)
    val ready = MutableStateFlow(false)
    val deepLink = MutableStateFlow<String?>(null)
    val guest = MutableStateFlow(false)
    var pendingCardToken = MutableStateFlow<String?>(null)

    init {
        api.onSessionLost = { me.value = null }
    }

    suspend fun bootstrap() {
        if (api.hasSession && api.refresh()) {
            loadMe()
        }
        ready.value = true
    }

    suspend fun loadMe(): Me? = try {
        api.me().also {
            me.value = it
            api.registerDevice()
        }
    } catch (e: ApiException) {
        if (e.status == 401) me.value = null
        me.value
    }

    suspend fun logout(all: Boolean = false) {
        if (all) api.logoutAll() else api.logout()
        me.value = null
        guest.value = false
    }
}

fun Throwable.userMessage(): String = when (this) {
    is ApiException -> message
    else -> message ?: "Что-то пошло не так"
}
