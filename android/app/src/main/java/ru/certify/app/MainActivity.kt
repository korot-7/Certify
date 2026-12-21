package ru.certify.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ru.certify.app.ui.CertifyRoot
import ru.certify.app.ui.CertifyTheme

class MainActivity : ComponentActivity() {
    private val state get() = (application as CertifyApp).state

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            CertifyTheme {
                CertifyRoot(state, this)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        val uri: Uri = intent?.data ?: return
        if (uri.scheme == "certify") state.deepLink.value = uri.toString()
    }
}
