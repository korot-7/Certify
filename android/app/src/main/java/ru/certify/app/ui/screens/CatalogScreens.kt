package ru.certify.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.certify.app.data.ApiException
import ru.certify.app.data.Listing
import ru.certify.app.data.PublicUser
import ru.certify.app.data.Review
import ru.certify.app.ui.AppState
import ru.certify.app.ui.Avatar
import ru.certify.app.ui.Badge
import ru.certify.app.ui.Banner
import ru.certify.app.ui.C
import ru.certify.app.ui.CATEGORIES
import ru.certify.app.ui.Card
import ru.certify.app.ui.Chip
import ru.certify.app.ui.EmptyState
import ru.certify.app.ui.ErrorText
import ru.certify.app.ui.Field
import ru.certify.app.ui.Loading
import ru.certify.app.ui.NumberedSteps
import ru.certify.app.ui.PrimaryButton
import ru.certify.app.ui.Routes
import ru.certify.app.ui.ScreenHeader
import ru.certify.app.ui.SecondaryButton
import ru.certify.app.ui.StatBox
import ru.certify.app.ui.StoreTile
import ru.certify.app.ui.T
import ru.certify.app.ui.Tone
import ru.certify.app.ui.date
import ru.certify.app.ui.plural
import ru.certify.app.ui.rub
import ru.certify.app.ui.userMessage

val SORTS = linkedMapOf(
    "discount" to "По скидке",
    "price_asc" to "Сначала дешевле",
    "price_desc" to "Сначала дороже",
    "expiry" to "Скоро сгорят",
    "new" to "Новые",
)

val SAFE_DEAL_STEPS = listOf(
    "Оплачиваете — деньги удерживаются, продавец их пока не получает",
    "Сразу получаете код и 72 часа, чтобы проверить его в магазине",
    "Код сработал — подтверждаете, и продавец получает деньги",
)

@Composable
fun ListingCardView(listing: Listing, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            StoreTile(listing.store)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(listing.store.name, style = T.Subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${CATEGORIES[listing.store.category] ?: ""} · до ${date(listing.expiresOn)}", style = T.Secondary)
            }
            Badge("−${listing.discountPercent}%", Tone.Primary)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                val balance = if (listing.balance != listing.faceValue) " · остаток ${rub(listing.balance)}" else ""
                Text("Номинал ${rub(listing.faceValue)}$balance", style = T.Secondary)
                Text(rub(listing.price), style = T.Price)
            }
            ExpiryBadge(listing)
        }
    }
}

@Composable
fun ExpiryBadge(listing: Listing) {
    if (listing.daysToExpiry <= 14) {
        val d = listing.daysToExpiry
        Badge("Сгорает через $d ${plural(d, "день", "дня", "дней")}", Tone.Warning)
    } else Badge("Проверено", Tone.Trust)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(state: AppState, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("discount") }
    var minDiscount by rememberSaveable { mutableStateOf(0f) }
    var faceMin by rememberSaveable { mutableStateOf("") }
    var faceMax by rememberSaveable { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(false) }
    val items = remember { mutableStateListOf<Listing>() }
    var total by remember { mutableStateOf(0) }
    var cursor by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf(0) }

    suspend fun load(more: Boolean) {
        try {
            val page = state.api.catalog(
                query.trim().ifBlank { null }, category.ifBlank { null }, sort,
                minDiscount.toInt().takeIf { it > 0 },
                faceMin.toLongOrNull()?.times(100), faceMax.toLongOrNull()?.times(100),
                if (more) cursor else null,
            )
            if (!more) items.clear()
            items.addAll(page.items)
            total = page.total
            cursor = page.nextCursor
            error = null
        } catch (e: Exception) {
            error = e.userMessage()
        }
    }

    LaunchedEffect(query, category, sort, version) {
        delay(300)
        loading = items.isEmpty()
        load(false)
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Каталог") {
            IconButton(
                onClick = { showFilters = true },
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, C.Line, RoundedCornerShape(12.dp)),
            ) { Icon(Icons.Outlined.Tune, contentDescription = "Фильтры", tint = C.Ink900) }
        }
        Row(
            Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(52.dp).clip(RoundedCornerShape(12.dp)).background(C.Field).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = C.Ink500)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Магазин, например, М.Видео", style = T.Body.copy(color = C.Ink500))
                BasicTextField(query, { query = it }, singleLine = true, textStyle = T.Body, modifier = Modifier.fillMaxWidth())
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Chip("Все", category == "") { category = "" } }
            items(CATEGORIES.entries.toList()) { (key, label) -> Chip(label, category == key) { category = key } }
        }
        Text(
            "$total ${plural(total.toLong(), "проверенный сертификат", "проверенных сертификата", "проверенных сертификатов")} · ${SORTS[sort]}",
            style = T.Secondary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { refreshing = true; load(false); refreshing = false } },
            modifier = Modifier.weight(1f),
        ) {
            when {
                loading -> Loading()
                error != null && items.isEmpty() -> Column(Modifier.padding(20.dp)) {
                    ErrorText(error)
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton("Повторить", onClick = { version++ })
                }
                items.isEmpty() -> EmptyState("Ничего не нашли", "Попробуйте изменить запрос или фильтры")
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items, key = { it.id }) { listing -> ListingCardView(listing) { nav.navigate(Routes.listing(listing.id)) } }
                    if (cursor != null) item {
                        LaunchedEffect(cursor) { load(true) }
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            Text("Загружаем ещё…", style = T.Secondary)
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }, containerColor = Color.White) {
            Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Фильтры и сортировка", style = T.Screen)
                Text("Сортировка", style = T.Caption)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SORTS.entries.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { (k, v) -> Chip(v, sort == k) { sort = k } } }
                    }
                }
                Text("Скидка не меньше ${minDiscount.toInt()}%", style = T.Caption)
                Slider(minDiscount, { minDiscount = it }, valueRange = 0f..50f, steps = 9, colors = SliderDefaults.colors(thumbColor = C.Primary, activeTrackColor = C.Primary))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(faceMin, { faceMin = it.filter(Char::isDigit) }, "Номинал от, ₽", Modifier.weight(1f), keyboard = KeyboardType.Number)
                    Field(faceMax, { faceMax = it.filter(Char::isDigit) }, "до, ₽", Modifier.weight(1f), keyboard = KeyboardType.Number)
                }
                PrimaryButton("Показать", onClick = { showFilters = false; version++ })
                SecondaryButton("Сбросить", onClick = {
                    minDiscount = 0f; faceMin = ""; faceMax = ""; sort = "discount"; showFilters = false; version++
                })
            }
        }
    }
}

@Composable
fun ListingScreen(state: AppState, nav: NavHostController, id: String) {
    val scope = rememberCoroutineScope()
    var listing by remember { mutableStateOf<Listing?>(null) }
    var similar by remember { mutableStateOf<List<Listing>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var buying by remember { mutableStateOf(false) }
    val idempotencyKey = remember { java.util.UUID.randomUUID().toString() }

    LaunchedEffect(id) {
        try {
            listing = state.api.listing(id)
            similar = runCatching { state.api.similar(id) }.getOrDefault(emptyList())
        } catch (e: Exception) {
            error = if (e is ApiException && e.status == 404) "Сертификат не найден или уже продан" else e.userMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Сертификат", onBack = { nav.popBackStack() })
        val l = listing
        if (l == null) {
            if (error != null) Column(Modifier.padding(20.dp)) { ErrorText(error) } else Loading()
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StoreTile(l.store, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(l.store.name, style = T.Screen)
                    Text(CATEGORIES[l.store.category] ?: "", style = T.Secondary)
                }
                Badge("−${l.discountPercent}%", Tone.Primary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rub(l.price), style = T.Display)
                Spacer(Modifier.width(12.dp))
                Badge("Экономия ${rub(l.savings)}", Tone.Trust)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatBox("НОМИНАЛ", rub(l.faceValue), Modifier.weight(1f))
                StatBox("ОСТАТОК", rub(l.balance), Modifier.weight(1f))
                StatBox("ДЕЙСТВУЕТ ДО", date(l.expiresOn), Modifier.weight(1f))
            }
            l.verification?.let {
                Banner(
                    Tone.Trust,
                    if (it.method == "api") "Проверено через магазин" else "Проверено модератором Certify",
                    "${date(it.verifiedAt)} · остаток ${rub(l.balance)} подтверждён",
                )
            }
            if (l.daysToExpiry <= 14) {
                Banner(Tone.Warning, "Сгорает через ${l.daysToExpiry} ${plural(l.daysToExpiry, "день", "дня", "дней")}", "Успейте воспользоваться сертификатом", icon = null)
            }
            SellerRow(l.seller) { nav.navigate(Routes.seller(l.seller.id)) }
            Card {
                Text("Безопасная сделка", style = T.Subtitle)
                Spacer(Modifier.height(12.dp))
                NumberedSteps(SAFE_DEAL_STEPS)
            }
            if (similar.isNotEmpty()) {
                Text("Похожие сертификаты", style = T.Subtitle)
                similar.forEach { s -> ListingCardView(s) { nav.navigate(Routes.listing(s.id)) } }
            }
            Spacer(Modifier.height(8.dp))
        }
        Column(Modifier.background(Color.White).padding(horizontal = 20.dp, vertical = 12.dp)) {
            ErrorText(error)
            if (error != null) Spacer(Modifier.height(8.dp))
            val mine = state.me.value?.id == l.seller.id
            PrimaryButton(
                when {
                    mine -> "Это ваш сертификат"
                    l.status != "active" -> "Сейчас забронирован"
                    else -> "Купить за ${rub(l.price)}"
                },
                enabled = !mine && l.status == "active",
                loading = buying,
                onClick = {
                    if (state.me.value == null) {
                        nav.navigate(Routes.LOGIN)
                        return@PrimaryButton
                    }
                    scope.launch {
                        buying = true
                        error = null
                        try {
                            val deal = state.api.createDeal(l.id, idempotencyKey)
                            nav.navigate(Routes.pay(deal.id))
                        } catch (e: ApiException) {
                            if (e.code == "phone_not_verified") nav.navigate(Routes.PHONE) else error = e.message
                        } catch (e: Exception) {
                            error = e.userMessage()
                        } finally {
                            buying = false
                        }
                    }
                },
            )
            Text(
                "Бронь на 15 минут · оплата картой или СБП",
                style = T.Secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
fun SellerRow(seller: PublicUser, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(seller.displayName)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(seller.displayName, style = T.BodyStrong)
                val rating = seller.rating?.let { "★ " + String.format("%.1f", it).replace('.', ',') + " · " } ?: ""
                val phone = if (seller.phoneVerified) " · телефон подтверждён" else ""
                Text("$rating${seller.dealsCount} ${plural(seller.dealsCount.toLong(), "сделка", "сделки", "сделок")}$phone", style = T.Secondary)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = C.Ink500)
        }
    }
}

@Composable
fun SellerScreen(state: AppState, nav: NavHostController, id: String) {
    var user by remember { mutableStateOf<PublicUser?>(null) }
    var reviews by remember { mutableStateOf<List<Review>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        try {
            user = state.api.user(id)
            reviews = state.api.reviews(id).items
        } catch (e: Exception) {
            error = e.userMessage()
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Продавец", onBack = { nav.popBackStack() })
        val u = user ?: run { if (error != null) Column(Modifier.padding(20.dp)) { ErrorText(error) } else Loading(); return@Column }
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(u.displayName, 56.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(u.displayName, style = T.Screen)
                            Text("на Certify с ${date(u.memberSince)}", style = T.Secondary)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatBox("РЕЙТИНГ", u.rating?.let { "★ " + String.format("%.1f", it) } ?: "—", Modifier.weight(1f))
                        StatBox("СДЕЛОК", "${u.dealsCount}", Modifier.weight(1f))
                        StatBox("ТЕЛЕФОН", if (u.phoneVerified) "Подтверждён" else "Нет", Modifier.weight(1f))
                    }
                }
            }
            item { Text("Отзывы · ${u.reviewsCount}", style = T.Subtitle) }
            if (reviews.isEmpty()) item { EmptyState("Отзывов пока нет", "Они появятся после завершённых сделок") }
            items(reviews, key = { it.id }) { r ->
                Card {
                    Row {
                        Text(r.author.displayName, style = T.BodyStrong, modifier = Modifier.weight(1f))
                        Text(date(r.createdAt), style = T.Secondary)
                    }
                    Text("★".repeat(r.score) + "☆".repeat(5 - r.score), style = T.Body.copy(color = C.Warning))
                    if (!r.text.isNullOrBlank()) Text(r.text, style = T.Secondary)
                }
            }
        }
    }
}
