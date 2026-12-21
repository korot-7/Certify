package ru.certify.app.ui.screens

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import ru.certify.app.data.AppNotification
import ru.certify.app.data.Payout
import ru.certify.app.data.PayoutMethod
import ru.certify.app.data.Referral
import ru.certify.app.data.SessionInfo
import ru.certify.app.ui.AppState
import ru.certify.app.ui.Avatar
import ru.certify.app.ui.Badge
import ru.certify.app.ui.Banner
import ru.certify.app.ui.C
import ru.certify.app.ui.Card
import ru.certify.app.ui.Divider
import ru.certify.app.ui.EmptyState
import ru.certify.app.ui.ErrorText
import ru.certify.app.ui.Field
import ru.certify.app.ui.Loading
import ru.certify.app.ui.PAYOUT_STATUS
import ru.certify.app.ui.PrimaryButton
import ru.certify.app.ui.Routes
import ru.certify.app.ui.ScreenHeader
import ru.certify.app.ui.SecondaryButton
import ru.certify.app.ui.StatBox
import ru.certify.app.ui.T
import ru.certify.app.ui.Tone
import ru.certify.app.ui.dateTime
import ru.certify.app.ui.openTab
import ru.certify.app.ui.rub
import ru.certify.app.ui.userMessage

@Composable
fun NotificationsScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<AppNotification>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) {
        try { items = state.api.notifications().items } catch (e: Exception) { error = e.userMessage() }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Уведомления") {
            TextButton(onClick = {
                scope.launch {
                    runCatching { state.api.readAll() }
                    state.loadMe()
                    version++
                }
            }) { Text("Прочитать все", style = T.Secondary.copy(color = C.Primary)) }
        }
        ErrorText(error)
        val list = items
        when {
            list == null -> Loading()
            list.isEmpty() -> EmptyState("Уведомлений нет", "Здесь появятся новости о сделках, проверках и выплатах")
            else -> LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { n ->
                    val dealId = n.payload["deal_id"]?.jsonPrimitive?.contentOrNull
                    val disputeId = n.payload["dispute_id"]?.jsonPrimitive?.contentOrNull
                    Card(onClick = {
                        scope.launch {
                            runCatching { state.api.read(n.id) }
                            state.loadMe()
                        }
                        when {
                            disputeId != null -> nav.navigate(Routes.dispute(disputeId))
                            dealId != null -> nav.navigate(Routes.deal(dealId))
                            n.type.startsWith("listing") -> nav.openTab(Routes.DEALS)
                            n.type.startsWith("payout") -> nav.navigate(Routes.PAYOUTS)
                        }
                    }) {
                        Row(verticalAlignment = Alignment.Top) {
                            if (n.readAt == null) {
                                Box(Modifier.padding(top = 8.dp).size(8.dp).clip(CircleShape).background(C.Primary))
                                Spacer(Modifier.width(10.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(n.title, style = T.BodyStrong)
                                Text(n.body, style = T.Secondary)
                                Spacer(Modifier.height(4.dp))
                                Text(dateTime(n.createdAt), style = T.Caption)
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun MenuRow(title: String, subtitle: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = T.Body)
            if (subtitle != null) Text(subtitle, style = T.Secondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = C.Ink500)
    }
}

@Composable
fun ProfileScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    val me by state.me.collectAsState()
    var cards by remember { mutableStateOf<List<PayoutMethod>>(emptyList()) }
    var editingName by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val cardToken by state.pendingCardToken.collectAsState()

    LaunchedEffect(cardToken) {
        state.loadMe()
        cards = runCatching { state.api.payoutMethods() }.getOrDefault(emptyList())
    }
    val m = me ?: return

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Профиль")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(m.displayName, 56.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.displayName, style = T.Screen)
                        Text(m.email, style = T.Secondary)
                    }
                    TextButton(onClick = { name = m.displayName; editingName = !editingName }) { Text("Изменить", color = C.Primary) }
                }
                if (editingName) {
                    Spacer(Modifier.height(12.dp))
                    Field(name, { name = it.take(40) }, "Имя для других пользователей")
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("Сохранить", onClick = {
                        scope.launch {
                            try { state.me.value = state.api.updateMe(displayName = name.trim()); editingName = false } catch (e: Exception) { error = e.userMessage() }
                        }
                    })
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatBox("РЕЙТИНГ", m.rating?.let { "★ " + String.format("%.1f", it) } ?: "—", Modifier.weight(1f))
                    StatBox("СДЕЛОК", "${m.dealsCount}", Modifier.weight(1f))
                    StatBox("ОТЗЫВОВ", "${m.reviewsCount}", Modifier.weight(1f))
                }
            }
            if (m.status == "warned") Banner(Tone.Warning, "Вам вынесено предупреждение", "Повторное нарушение приведёт к блокировке", icon = null)
            Card {
                Text("Телефон", style = T.Caption)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.phone ?: "Не указан", style = T.BodyStrong, modifier = Modifier.weight(1f))
                    if (m.phoneVerified) Badge("Подтверждён", Tone.Trust)
                    else TextButton(onClick = { nav.navigate(Routes.PHONE) }) { Text("Подтвердить", color = C.Primary) }
                }
            }
            Card {
                Text("Карта для выплат", style = T.Caption)
                if (cards.isEmpty()) {
                    Text("Не привязана", style = T.BodyStrong)
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton("Привязать карту", onClick = { nav.navigate(Routes.CARD) })
                } else cards.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Карта ${c.cardMask}", style = T.BodyStrong, modifier = Modifier.weight(1f))
                        TextButton(onClick = { nav.navigate(Routes.CARD) }) { Text("Заменить", color = C.Primary) }
                        TextButton(onClick = {
                            scope.launch {
                                try {
                                    state.api.unbindCard(c.id)
                                    cards = state.api.payoutMethods()
                                    state.loadMe()
                                } catch (e: Exception) { error = e.userMessage() }
                            }
                        }) { Text("Удалить", color = C.Danger) }
                    }
                }
                Divider()
                MenuRow("История выплат") { nav.navigate(Routes.PAYOUTS) }
            }
            Card {
                MenuRow("Пригласить друга", "Комиссия 5% вместо 10% на следующую продажу · доступно: ${m.commissionDiscounts}") { nav.navigate(Routes.REFERRAL) }
                Divider()
                MenuRow("Активные сеансы") { nav.navigate(Routes.SESSIONS) }
                Divider()
                MenuRow("Адрес сервера", state.api.baseUrl) { nav.navigate(Routes.SERVER) }
            }
            Card {
                Text("Уведомления", style = T.Caption)
                SettingSwitch("Push-уведомления", m.notifyPush) { v -> scope.launch { runCatching { state.me.value = state.api.updateMe(notifyPush = v) } } }
                SettingSwitch("Письма на e-mail", m.notifyEmail) { v -> scope.launch { runCatching { state.me.value = state.api.updateMe(notifyEmail = v) } } }
            }
            ErrorText(error)
            SecondaryButton("Выйти", onClick = { scope.launch { state.logout(); nav.navigate(Routes.LOGIN) { popUpTo(0) { inclusive = true } } } })
            SecondaryButton("Выйти на всех устройствах", color = C.Danger, onClick = {
                scope.launch { state.logout(all = true); nav.navigate(Routes.LOGIN) { popUpTo(0) { inclusive = true } } }
            })
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingSwitch(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = T.Body, modifier = Modifier.weight(1f))
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = C.Primary))
    }
}

@Composable
fun PayoutsScreen(state: AppState, nav: NavHostController) {
    var items by remember { mutableStateOf<List<Payout>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { try { items = state.api.payouts().items } catch (e: Exception) { error = e.userMessage() } }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Выплаты", onBack = { nav.popBackStack() })
        ErrorText(error)
        val list = items
        when {
            list == null -> Loading()
            list.isEmpty() -> EmptyState("Выплат пока нет", "Деньги за проданные сертификаты появятся здесь")
            else -> LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { p ->
                    Card(onClick = { p.dealId?.let { nav.navigate(Routes.deal(it)) } }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rub(p.amount), style = T.Price.copy(fontSize = 18.sp))
                                Text("Сделка № ${p.dealNumber ?: "—"} · ${p.cardMask ?: "карта не указана"}", style = T.Secondary)
                                Text(dateTime(p.createdAt), style = T.Caption)
                            }
                            Badge(
                                PAYOUT_STATUS[p.status] ?: p.status,
                                when (p.status) { "succeeded" -> Tone.Trust; "failed" -> Tone.Danger; "sent" -> Tone.Primary; else -> Tone.Neutral },
                            )
                        }
                        if (p.lastError != null && p.status != "succeeded") {
                            Spacer(Modifier.height(6.dp))
                            Text(p.lastError, style = T.Secondary.copy(color = C.Danger))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReferralScreen(state: AppState, nav: NavHostController, activity: Activity) {
    var referral by remember { mutableStateOf<Referral?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { try { referral = state.api.referral() } catch (e: Exception) { error = e.userMessage() } }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Пригласить друга", onBack = { nav.popBackStack() })
        val r = referral ?: run { if (error != null) ErrorText(error) else Loading(); return@Column }
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Banner(Tone.Primary, "Комиссия 5% вместо 10%", "За каждого друга, который завершит первую сделку, вы получаете сниженную комиссию на одну продажу", icon = null)
            Card {
                Text("ВАШ КОД", style = T.Caption)
                Text(r.code, style = T.Display.copy(color = C.Primary))
                Text(r.link, style = T.Secondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatBox("ПРИГЛАШЕНО", "${r.invitedCount}", Modifier.weight(1f))
                StatBox("С НАГРАДОЙ", "${r.rewardedCount}", Modifier.weight(1f))
                StatBox("ДОСТУПНО", "${r.rewardsAvailable}", Modifier.weight(1f))
            }
            PrimaryButton("Поделиться ссылкой", onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Покупай подарочные сертификаты со скидкой в Certify: ${r.link} (код ${r.code})")
                }
                activity.startActivity(Intent.createChooser(send, "Пригласить в Certify"))
            })
        }
    }
}

@Composable
fun SessionsScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<SessionInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { try { items = state.api.sessions() } catch (e: Exception) { error = e.userMessage() } }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Активные сеансы", onBack = { nav.popBackStack() })
        ErrorText(error)
        val list = items ?: run { Loading(); return@Column }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { s ->
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.deviceName ?: "Неизвестное устройство", style = T.BodyStrong)
                            Text("${s.ip ?: "—"} · ${dateTime(s.createdAt)}", style = T.Secondary)
                        }
                        if (s.current) Badge("Это устройство", Tone.Trust)
                    }
                }
            }
        }
        Column(Modifier.padding(20.dp)) {
            SecondaryButton("Завершить все сеансы", color = C.Danger, onClick = {
                scope.launch { state.logout(all = true); nav.navigate(Routes.LOGIN) { popUpTo(0) { inclusive = true } } }
            })
        }
    }
}
