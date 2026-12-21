package ru.certify.app.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ru.certify.app.ui.screens.CardBindingScreen
import ru.certify.app.ui.screens.CatalogScreen
import ru.certify.app.ui.screens.DealScreen
import ru.certify.app.ui.screens.DealsScreen
import ru.certify.app.ui.screens.DisputeScreen
import ru.certify.app.ui.screens.ForgotPasswordScreen
import ru.certify.app.ui.screens.ListingScreen
import ru.certify.app.ui.screens.LoginRequired
import ru.certify.app.ui.screens.LoginScreen
import ru.certify.app.ui.screens.NotificationsScreen
import ru.certify.app.ui.screens.OpenDisputeScreen
import ru.certify.app.ui.screens.PaymentScreen
import ru.certify.app.ui.screens.PayoutsScreen
import ru.certify.app.ui.screens.PhoneScreen
import ru.certify.app.ui.screens.ProfileScreen
import ru.certify.app.ui.screens.ReferralScreen
import ru.certify.app.ui.screens.RegisterScreen
import ru.certify.app.ui.screens.ReviewScreen
import ru.certify.app.ui.screens.SellScreen
import ru.certify.app.ui.screens.SellerScreen
import ru.certify.app.ui.screens.ServerScreen
import ru.certify.app.ui.screens.SessionsScreen
import ru.certify.app.ui.screens.VerifyEmailScreen

object Routes {
    const val CATALOG = "catalog"
    const val DEALS = "deals"
    const val NOTIFICATIONS = "notifications"
    const val PROFILE = "profile"
    const val SELL = "sell"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val FORGOT = "forgot"
    const val PHONE = "phone"
    const val SERVER = "server"
    const val CARD = "card"
    const val PAYOUTS = "payouts"
    const val REFERRAL = "referral"
    const val SESSIONS = "sessions"
    fun listing(id: String) = "listing/$id"
    fun seller(id: String) = "seller/$id"
    fun deal(id: String) = "deal/$id"
    fun pay(id: String) = "pay/$id"
    fun dispute(id: String) = "dispute/$id"
    fun openDispute(dealId: String) = "open-dispute/$dealId"
    fun review(dealId: String) = "review/$dealId"
    fun verify(email: String) = "verify/${android.net.Uri.encode(email)}"
}

private val TAB_ROUTES = setOf(Routes.CATALOG, Routes.DEALS, Routes.NOTIFICATIONS, Routes.PROFILE)

@Composable
fun CertifyRoot(state: AppState, activity: Activity) {
    val nav = rememberNavController()
    val ready by state.ready.collectAsState()
    val me by state.me.collectAsState()
    val deepLink by state.deepLink.collectAsState()

    LaunchedEffect(Unit) { state.bootstrap() }

    if (!ready) {
        Box(Modifier.fillMaxSize().background(C.Ground)) { Loading() }
        return
    }

    LaunchedEffect(deepLink, ready) {
        val link = deepLink ?: return@LaunchedEffect
        val uri = android.net.Uri.parse(link)
        when (uri.host) {
            "listings" -> uri.pathSegments.firstOrNull()?.let { nav.navigate(Routes.listing(it)) }
            "deals" -> uri.pathSegments.firstOrNull()?.let { nav.navigate(Routes.deal(it)) }
        }
        state.deepLink.value = null
    }

    val start = remember { if (state.me.value != null) Routes.CATALOG else Routes.LOGIN }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    Column(Modifier.fillMaxSize().background(C.Ground)) {
        Box(Modifier.weight(1f).statusBarsPadding()) {
            NavHost(nav, startDestination = start) {
                composable(Routes.LOGIN) { LoginScreen(state, nav) }
                composable(Routes.REGISTER) { RegisterScreen(state, nav) }
                composable("verify/{email}", arguments = listOf(navArgument("email") { type = NavType.StringType })) {
                    VerifyEmailScreen(state, nav, it.arguments?.getString("email").orEmpty())
                }
                composable(Routes.FORGOT) { ForgotPasswordScreen(state, nav) }
                composable(Routes.PHONE) { PhoneScreen(state, nav) }
                composable(Routes.SERVER) { ServerScreen(state, nav) }
                composable(Routes.CATALOG) { CatalogScreen(state, nav) }
                composable(Routes.DEALS) { Protected(state, nav) { DealsScreen(state, nav) } }
                composable(Routes.NOTIFICATIONS) { Protected(state, nav) { NotificationsScreen(state, nav) } }
                composable(Routes.PROFILE) { Protected(state, nav) { ProfileScreen(state, nav) } }
                composable(Routes.SELL) { Protected(state, nav) { SellScreen(state, nav) } }
                composable(Routes.CARD) { CardBindingScreen(state, nav) }
                composable(Routes.PAYOUTS) { PayoutsScreen(state, nav) }
                composable(Routes.REFERRAL) { ReferralScreen(state, nav, activity) }
                composable(Routes.SESSIONS) { SessionsScreen(state, nav) }
                composable("listing/{id}") { ListingScreen(state, nav, it.arguments?.getString("id").orEmpty()) }
                composable("seller/{id}") { SellerScreen(state, nav, it.arguments?.getString("id").orEmpty()) }
                composable("deal/{id}") { DealScreen(state, nav, it.arguments?.getString("id").orEmpty(), activity) }
                composable("pay/{id}") { PaymentScreen(state, nav, it.arguments?.getString("id").orEmpty()) }
                composable("dispute/{id}") { DisputeScreen(state, nav, it.arguments?.getString("id").orEmpty()) }
                composable("open-dispute/{id}") { OpenDisputeScreen(state, nav, it.arguments?.getString("id").orEmpty()) }
                composable("review/{id}") { ReviewScreen(state, nav, it.arguments?.getString("id").orEmpty()) }
            }
        }
        if (route in TAB_ROUTES) BottomBar(nav, route, me?.unreadNotifications ?: 0)
    }
}

@Composable
private fun Protected(state: AppState, nav: NavHostController, content: @Composable () -> Unit) {
    val me by state.me.collectAsState()
    if (me == null) LoginRequired(nav) else content()
}

fun NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(Routes.CATALOG) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(nav: NavHostController, route: String?, unread: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(12.dp)
            .background(Color.White)
            .navigationBarsPadding()
            .height(68.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabItem("Каталог", Icons.Outlined.GridView, route == Routes.CATALOG) { nav.openTab(Routes.CATALOG) }
        TabItem("Сделки", Icons.Outlined.SwapHoriz, route == Routes.DEALS) { nav.openTab(Routes.DEALS) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { nav.navigate(Routes.SELL) }) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(C.Primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Add, contentDescription = "Продать", tint = Color.White)
                }
                Text("Продать", style = T.Caption.copy(color = C.Primary, letterSpacing = 0.sp, fontSize = 11.sp))
            }
        }
        TabItem("Уведомл.", Icons.Outlined.Notifications, route == Routes.NOTIFICATIONS, badge = unread) { nav.openTab(Routes.NOTIFICATIONS) }
        TabItem("Профиль", Icons.Outlined.Person, route == Routes.PROFILE) { nav.openTab(Routes.PROFILE) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(label: String, icon: ImageVector, selected: Boolean, badge: Int = 0, onClick: () -> Unit) {
    val color = if (selected) C.Primary else C.Ink500
    Column(
        Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(24.dp))
            if (badge > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(start = 14.dp).size(16.dp).clip(CircleShape).background(C.Danger),
                    contentAlignment = Alignment.Center,
                ) { Text(if (badge > 9) "9+" else "$badge", style = T.Caption.copy(color = Color.White, fontSize = 9.sp, letterSpacing = 0.sp)) }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(label, style = T.Caption.copy(color = color, letterSpacing = 0.sp, fontSize = 11.sp))
    }
}
