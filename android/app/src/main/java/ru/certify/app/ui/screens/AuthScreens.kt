package ru.certify.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import ru.certify.app.R
import ru.certify.app.data.ApiException
import ru.certify.app.ui.AppState
import ru.certify.app.ui.C
import ru.certify.app.ui.ErrorText
import ru.certify.app.ui.Field
import ru.certify.app.ui.PrimaryButton
import ru.certify.app.ui.Routes
import ru.certify.app.ui.ScreenHeader
import ru.certify.app.ui.SecondaryButton
import ru.certify.app.ui.T
import ru.certify.app.ui.Tone
import ru.certify.app.ui.Banner
import ru.certify.app.ui.userMessage

@Composable
fun AuthScaffold(title: String, subtitle: String?, onBack: (() -> Unit)?, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader(if (onBack == null) "" else title, onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (onBack == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(C.Primary), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(64.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("Certify", style = T.Display)
                }
                Text(title, style = T.Screen)
            }
            if (subtitle != null) Text(subtitle, style = T.Secondary)
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun afterAuth(state: AppState, nav: NavHostController) {
    state.guest.value = false
    nav.navigate(Routes.CATALOG) { popUpTo(0) { inclusive = true } }
}

@Composable
fun LoginScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    AuthScaffold("Вход", "Покупайте и продавайте подарочные сертификаты с безопасной сделкой", null) {
        Field(email, { email = it.trim() }, "E-mail", placeholder = "you@example.com", keyboard = KeyboardType.Email)
        Field(password, { password = it }, "Пароль", password = true)
        ErrorText(error)
        PrimaryButton("Войти", loading = loading, enabled = email.isNotBlank() && password.isNotBlank(), onClick = {
            scope.launch {
                loading = true
                error = null
                try {
                    state.api.login(email, password)
                    state.loadMe()
                    afterAuth(state, nav)
                } catch (e: ApiException) {
                    if (e.code == "email_not_verified") {
                        runCatching { state.api.resendEmail(email) }
                        nav.navigate(Routes.verify(email))
                    } else error = e.message
                } catch (e: Exception) {
                    error = e.userMessage()
                } finally {
                    loading = false
                }
            }
        })
        SecondaryButton("Создать аккаунт", onClick = { nav.navigate(Routes.REGISTER) })
        Text(
            "Забыли пароль?",
            style = T.BodyStrong.copy(color = C.Primary),
            modifier = Modifier.fillMaxWidth().clickable { nav.navigate(Routes.FORGOT) }.padding(8.dp),
            textAlign = TextAlign.Center,
        )
        Text(
            "Смотреть каталог без входа",
            style = T.Secondary,
            modifier = Modifier.fillMaxWidth().clickable {
                state.guest.value = true
                nav.navigate(Routes.CATALOG) { popUpTo(0) { inclusive = true } }
            }.padding(8.dp),
            textAlign = TextAlign.Center,
        )
        Text(
            "Сервер: ${state.api.baseUrl}",
            style = T.Caption,
            modifier = Modifier.fillMaxWidth().clickable { nav.navigate(Routes.SERVER) }.padding(8.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun RegisterScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var referral by remember { mutableStateOf("") }
    var accept by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    AuthScaffold("Регистрация", "Пароль — не короче 8 символов, с буквами и цифрами", { nav.popBackStack() }) {
        Field(email, { email = it.trim() }, "E-mail", keyboard = KeyboardType.Email)
        Field(password, { password = it }, "Пароль", password = true)
        Field(referral, { referral = it.uppercase() }, "Код приглашения (необязательно)", placeholder = "ANA7K2")
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { accept = !accept }) {
            Checkbox(accept, { accept = it }, colors = CheckboxDefaults.colors(checkedColor = C.Primary))
            Text("Принимаю условия сервиса и политику обработки персональных данных", style = T.Secondary)
        }
        ErrorText(error)
        PrimaryButton("Получить код на e-mail", loading = loading, enabled = accept && email.isNotBlank() && password.isNotBlank(), onClick = {
            scope.launch {
                loading = true
                error = null
                try {
                    state.api.register(email, password, referral)
                    nav.navigate(Routes.verify(email))
                } catch (e: Exception) {
                    error = e.userMessage()
                } finally {
                    loading = false
                }
            }
        })
    }
}

@Composable
fun VerifyEmailScreen(state: AppState, nav: NavHostController, email: String) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    AuthScaffold("Подтверждение e-mail", "Мы отправили 6-значный код на $email. В тестовом стенде письма приходят в Mailpit: http://localhost:8025", { nav.popBackStack() }) {
        Field(code, { code = it.filter(Char::isDigit).take(6) }, "Код из письма", keyboard = KeyboardType.NumberPassword)
        ErrorText(error)
        if (info != null) Banner(Tone.Trust, info!!, icon = null)
        PrimaryButton("Подтвердить", loading = loading, enabled = code.length == 6, onClick = {
            scope.launch {
                loading = true
                error = null
                try {
                    state.api.verifyEmail(email, code)
                    state.loadMe()
                    afterAuth(state, nav)
                } catch (e: Exception) {
                    error = e.userMessage()
                } finally {
                    loading = false
                }
            }
        })
        SecondaryButton("Отправить код ещё раз", onClick = {
            scope.launch {
                error = null
                try {
                    state.api.resendEmail(email)
                    info = "Новый код отправлен"
                } catch (e: Exception) {
                    error = e.userMessage()
                }
            }
        })
    }
}

@Composable
fun ForgotPasswordScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    AuthScaffold("Восстановление пароля", "После смены пароля все сессии будут завершены", { nav.popBackStack() }) {
        Field(email, { email = it.trim() }, "E-mail", keyboard = KeyboardType.Email)
        if (sent) {
            Field(code, { code = it.filter(Char::isDigit).take(6) }, "Код из письма", keyboard = KeyboardType.NumberPassword)
            Field(password, { password = it }, "Новый пароль", password = true)
        }
        ErrorText(error)
        if (done) {
            Banner(Tone.Trust, "Пароль изменён", "Войдите с новым паролем")
            PrimaryButton("Ко входу", onClick = { nav.popBackStack() })
        } else {
            PrimaryButton(if (sent) "Сменить пароль" else "Получить код", loading = loading, enabled = email.isNotBlank(), onClick = {
                scope.launch {
                    loading = true
                    error = null
                    try {
                        if (!sent) {
                            state.api.forgotPassword(email)
                            sent = true
                        } else {
                            state.api.resetPassword(email, code, password)
                            done = true
                        }
                    } catch (e: Exception) {
                        error = e.userMessage()
                    } finally {
                        loading = false
                    }
                }
            })
        }
    }
}

@Composable
fun PhoneScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf("+7") }
    var code by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    AuthScaffold(
        "Подтверждение телефона",
        "Покупать и продавать можно только с подтверждённым номером. SMS в тестовом стенде приходят в Mailpit.",
        { nav.popBackStack() },
    ) {
        Field(phone, { phone = "+" + it.filter(Char::isDigit).take(15) }, "Номер телефона", keyboard = KeyboardType.Phone)
        if (sent) Field(code, { code = it.filter(Char::isDigit).take(6) }, "Код из SMS", keyboard = KeyboardType.NumberPassword)
        ErrorText(error)
        PrimaryButton(if (sent) "Подтвердить" else "Получить код", loading = loading, onClick = {
            scope.launch {
                loading = true
                error = null
                try {
                    if (!sent) {
                        state.api.sendPhoneCode(phone)
                        sent = true
                    } else {
                        state.api.verifyPhone(phone, code)
                        state.loadMe()
                        nav.popBackStack()
                    }
                } catch (e: Exception) {
                    error = e.userMessage()
                } finally {
                    loading = false
                }
            }
        })
        if (sent) SecondaryButton("Отправить код ещё раз", onClick = { sent = false; code = "" })
    }
}

@Composable
fun ServerScreen(state: AppState, nav: NavHostController) {
    var url by remember { mutableStateOf(state.store.apiUrl) }
    AuthScaffold(
        "Адрес сервера",
        "Эмулятор Android: http://10.0.2.2:8000. Реальное устройство: http://<IP компьютера в Wi‑Fi сети>:8000",
        { nav.popBackStack() },
    ) {
        Field(url, { url = it.trim() }, "URL бэкенда", keyboard = KeyboardType.Uri)
        PrimaryButton("Сохранить", onClick = {
            state.store.apiUrl = url
            nav.popBackStack()
        })
    }
}

@Composable
fun LoginRequired(nav: NavHostController) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Войдите в Certify", style = T.Screen)
        Spacer(Modifier.height(8.dp))
        Text("Чтобы покупать, продавать и следить за сделками, нужен аккаунт", style = T.Secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        PrimaryButton("Войти или зарегистрироваться", onClick = { nav.navigate(Routes.LOGIN) })
    }
}
