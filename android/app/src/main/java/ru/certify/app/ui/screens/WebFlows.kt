package ru.certify.app.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.certify.app.ui.AppState
import ru.certify.app.ui.ErrorText
import ru.certify.app.ui.Loading
import ru.certify.app.ui.Routes
import ru.certify.app.ui.ScreenHeader
import ru.certify.app.ui.userMessage

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InterceptingWebView(url: String, modifier: Modifier = Modifier, onCertifyUrl: (Uri) -> Unit) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val target = request.url
                        if (target.scheme == "certify") {
                            onCertifyUrl(target)
                            return true
                        }
                        return false
                    }
                }
                loadUrl(url)
            }
        },
    )
}

@Composable
fun PaymentScreen(state: AppState, nav: NavHostController, dealId: String) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var finishing by remember { mutableStateOf(false) }

    LaunchedEffect(dealId) {
        try {
            var deal = state.api.deal(dealId)
            if (deal.status != "reserved") {
                nav.popBackStack()
                nav.navigate(Routes.deal(dealId))
                return@LaunchedEffect
            }
            if (deal.payment?.status == "failed" || deal.payment?.confirmationUrl == null) deal = state.api.retryPayment(dealId)
            url = deal.payment?.confirmationUrl
        } catch (e: Exception) {
            error = e.userMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Оплата", onBack = { nav.popBackStack(); nav.navigate(Routes.deal(dealId)) })
        when {
            error != null -> Column(Modifier.padding(20.dp)) { ErrorText(error) }
            url == null || finishing -> Loading()
            else -> InterceptingWebView(url!!, Modifier.fillMaxSize()) {
                finishing = true
                scope.launch {
                    for (attempt in 0 until 10) {
                        val d = runCatching { state.api.deal(dealId) }.getOrNull()
                        if (d != null && (d.status != "reserved" || d.payment?.status == "failed")) break
                        delay(700)
                    }
                    nav.popBackStack()
                    nav.navigate(Routes.deal(dealId))
                }
            }
        }
    }
}

@Composable
fun CardBindingScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var binding by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            url = state.api.cardWidget().widgetUrl
        } catch (e: Exception) {
            error = e.userMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Карта для выплат", onBack = { nav.popBackStack() })
        when {
            error != null -> Column(Modifier.padding(20.dp)) { ErrorText(error) }
            url == null || binding -> Loading()
            else -> InterceptingWebView(url!!, Modifier.fillMaxSize()) { uri ->
                val token = uri.getQueryParameter("token") ?: return@InterceptingWebView
                binding = true
                scope.launch {
                    try {
                        state.api.bindCard(token)
                        state.loadMe()
                        state.pendingCardToken.value = token
                        nav.popBackStack()
                    } catch (e: Exception) {
                        binding = false
                        error = e.userMessage()
                    }
                }
            }
        }
    }
}
