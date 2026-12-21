package ru.certify.app

import android.app.Application
import ru.certify.app.data.ApiClient
import ru.certify.app.data.SessionStore
import ru.certify.app.ui.AppState

class CertifyApp : Application() {
    lateinit var state: AppState
        private set

    override fun onCreate() {
        super.onCreate()
        val store = SessionStore(this)
        state = AppState(store, ApiClient(store))
    }
}
