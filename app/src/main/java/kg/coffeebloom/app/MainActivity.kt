package kg.coffeebloom.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class BloomApplication : Application() {
    internal val store by lazy { BloomStore(this) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(BackgroundColor.toArgb())
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val store = (application as BloomApplication).store
        setContent {
            MaterialTheme(colorScheme = bloomColors) {
                BloomRoot(store)
            }
        }
    }
}

private enum class Screen { Menu, Search, Cart, Orders, Profile, ProfileInfo, SignIn, Product, Checkout, Order, Location, CafeMap, Tables, Scan, Club, Story, Onboarding }

@Composable
private fun BloomRoot(store: BloomStore) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context) { preloadCatalogPhotos(context) }
    Surface(Modifier.fillMaxSize(), color = BackgroundColor) {
        if (store.loaded) {
            BloomNavigation(store)
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(32.dp))
            }
        }
    }
}

@Composable
private fun BloomNavigation(store: BloomStore) {
    var screen by rememberSaveable { mutableStateOf(if (store.data.onboardingSeen) Screen.Menu else Screen.Onboarding) }
    var productOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var cartOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var locationOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var mapOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var orderOrigin by rememberSaveable { mutableStateOf(Screen.Orders) }
    var onboardingOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var tablesOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var clubOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var profileInfoOrigin by rememberSaveable { mutableStateOf(Screen.Profile) }
    var profileInfo by rememberSaveable { mutableStateOf(ProfileSection.Loyalty) }
    var signInOrigin by rememberSaveable { mutableStateOf(Screen.Profile) }
    var afterSignIn by rememberSaveable { mutableStateOf(Screen.Profile) }
    var productId by rememberSaveable { mutableStateOf<String?>(null) }
    var orderId by rememberSaveable { mutableStateOf<String?>(null) }
    var cardDialog by rememberSaveable { mutableStateOf(false) }
    var cartComment by rememberSaveable { mutableStateOf("") }
    var guestCart by rememberSaveable(stateSaver = Saver<List<CartLine>, String>(
        save = { Json.encodeToString(it) }, restore = { Json.decodeFromString<List<CartLine>>(it) }
    )) { mutableStateOf(emptyList()) }
    var guestTable by rememberSaveable { mutableStateOf<Int?>(null) }
    var guestModeSelected by rememberSaveable { mutableStateOf(false) }
    val phone = store.data.phone
    val signedIn = store.data.customer != null
    val customer = store.data.customer ?: Customer(cart = guestCart, table = guestTable)
    val activeOrder = remember(customer.orders) { customer.orders.firstOrNull { !it.completed } }
    val tabsState = rememberSaveableStateHolder()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var noticeJob by remember { mutableStateOf<Job?>(null) }

    fun notice(text: String) {
        noticeJob?.cancel()
        noticeJob = scope.launch { snack.showSnackbar(text) }
    }
    fun addToCart(selection: CartLine) {
        if (signedIn) store.editCustomer { it.copy(cart = it.cart.withLine(selection)) }
        else guestCart = guestCart.withLine(selection)
    }
    fun adjustCart(lineKey: String, delta: Int) {
        if (signedIn) store.adjustCartQuantity(lineKey, delta)
        else guestCart = guestCart.withQuantityChange(lineKey, delta)
        if ((store.data.customer?.cart ?: guestCart).isEmpty()) cartComment = ""
    }
    fun clearCart() {
        if (signedIn) store.editCustomer { it.copy(cart = emptyList()) }
        else guestCart = emptyList()
        cartComment = ""
    }
    fun setTable(table: Int?) {
        if (signedIn) store.editCustomer { it.copy(table = table) }
        else {
            guestTable = table
            guestModeSelected = true
        }
    }
    fun openProduct(product: Product) {
        tabsState.removeState("product")
        productId = product.id
        productOrigin = screen
        screen = Screen.Product
    }
    fun openCart() {
        cartOrigin = screen
        screen = Screen.Cart
    }
    fun openLocation() {
        locationOrigin = screen
        screen = Screen.Location
    }
    fun openMap() {
        mapOrigin = screen
        screen = Screen.CafeMap
    }
    fun openOrder(order: Order, origin: Screen) {
        orderId = order.id
        orderOrigin = origin
        screen = Screen.Order
    }
    fun openOnboarding() {
        onboardingOrigin = screen
        screen = Screen.Onboarding
    }
    fun finishOnboarding(destination: Screen) {
        store.finishOnboarding()
        screen = destination
    }
    fun openClub() {
        clubOrigin = screen
        screen = Screen.Club
    }
    fun requestSignIn(destination: Screen) {
        signInOrigin = screen
        afterSignIn = destination
        screen = Screen.SignIn
    }
    fun openInfo(section: ProfileSection) {
        tabsState.removeState("profile-info")
        profileInfo = section
        profileInfoOrigin = screen
        if (section == ProfileSection.Promo && !signedIn) requestSignIn(Screen.ProfileInfo)
        else screen = Screen.ProfileInfo
    }
    fun goBack() {
        screen = when (screen) {
            Screen.Product -> productOrigin
            Screen.Cart -> cartOrigin
            Screen.Location -> locationOrigin
            Screen.CafeMap -> mapOrigin
            Screen.ProfileInfo -> profileInfoOrigin
            Screen.SignIn -> signInOrigin
            Screen.Checkout -> Screen.Cart
            Screen.Order -> {
                orderId = null
                orderOrigin
            }
            Screen.Onboarding -> {
                store.finishOnboarding()
                onboardingOrigin
            }
            Screen.Tables -> tablesOrigin
            Screen.Scan -> Screen.Tables
            Screen.Club -> clubOrigin
            Screen.Orders -> Screen.Profile
            else -> Screen.Menu
        }
    }
    fun tablesFrom(origin: Screen) {
        tabsState.removeState("tables")
        tablesOrigin = origin
        screen = Screen.Tables
    }

    val sheet = screen in setOf(Screen.Search, Screen.Cart, Screen.SignIn, Screen.Product, Screen.Checkout,
        Screen.ProfileInfo, Screen.Order, Screen.Orders, Screen.Tables, Screen.Club)
    val entrance = remember(screen) { Animatable(0f) }
    LaunchedEffect(entrance) {
        entrance.animateTo(1f, tween(if (sheet) 280 else 220, easing = FastOutSlowInEasing))
    }

    val showNotices = screen != Screen.Cart
    LaunchedEffect(showNotices) {
        if (!showNotices) noticeJob?.cancel()
    }
    BackHandler(screen != Screen.Menu) { goBack() }
    Scaffold(
        containerColor = BackgroundColor,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { if (showNotices) SnackbarHost(snack) },
        bottomBar = {
            if (screen == Screen.Menu && (customer.cart.isNotEmpty() || activeOrder != null)) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center) {
                    val button = Modifier.widthIn(max = 576.dp).fillMaxWidth().height(56.dp)
                    if (customer.cart.isNotEmpty()) {
                        PrimaryButton("Корзина · ${som(customer.cart.sumOf(CartLine::price))}", button, onClick = ::openCart)
                    } else if (activeOrder != null) {
                        PrimaryButton("Заказ #${activeOrder.number}", button) { openOrder(activeOrder, Screen.Menu) }
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 600.dp).fillMaxSize().graphicsLayer {
                val remaining = 1f - entrance.value
                translationY = (if (sheet) 64.dp else 16.dp).toPx() * remaining
                alpha = 1f - .32f * remaining
            }) {
                when (screen) {
                    Screen.Menu -> tabsState.SaveableStateProvider("menu") {
                        MenuScreen(
                            table = customer.table,
                            onProfile = { screen = Screen.Profile },
                            onSearch = { tabsState.removeState("search"); screen = Screen.Search },
                            onProduct = ::openProduct,
                            onLocation = ::openLocation,
                            onCafeMap = ::openMap,
                            onClub = { screen = Screen.Story },
                            onOnboarding = ::openOnboarding,
                            onTables = { tablesFrom(Screen.Menu) }
                        )
                    }
                    Screen.Search -> tabsState.SaveableStateProvider("search") { SearchScreen(::goBack, ::openProduct) }
                    Screen.Cart -> tabsState.SaveableStateProvider("cart") {
                        CartScreen(customer, cartComment, { cartComment = it }, ::goBack, { screen = Screen.Menu },
                            ::openLocation, { openInfo(ProfileSection.Promo) }, ::clearCart, ::adjustCart) {
                            if (signedIn) screen = Screen.Checkout else requestSignIn(Screen.Checkout)
                        }
                    }
                    Screen.Orders -> tabsState.SaveableStateProvider("orders") {
                        OrdersScreen(customer.orders, { openOrder(it, Screen.Orders) }, { screen = Screen.Menu }, ::goBack)
                    }
                    Screen.Profile -> ProfileScreen(customer, phone, ::goBack, { requestSignIn(Screen.Profile) },
                        { name -> store.editCustomer { it.copy(name = name) } }, { cardDialog = true },
                        { tablesFrom(Screen.Profile) }, ::openInfo, ::openLocation, ::openOnboarding,
                        { if (signedIn) screen = Screen.Orders else requestSignIn(Screen.Orders) }, {
                            cartComment = ""
                            store.signOut()
                        })
                    Screen.ProfileInfo -> tabsState.SaveableStateProvider("profile-info") {
                        ProfileInfoScreen(profileInfo, signedIn, ::goBack, ::openClub,
                            { requestSignIn(Screen.ProfileInfo) }, store::redeemGift)
                    }
                    Screen.SignIn -> SignIn(::goBack) { number ->
                        val table = if (guestModeSelected) guestTable else store.data.customers[number]?.table
                        store.signIn(number, guestCart, table)
                        guestCart = emptyList()
                        guestTable = null
                        guestModeSelected = false
                        screen = afterSignIn
                    }
                    Screen.Product -> {
                        val product = productById[productId]
                        if (product == null) {
                            PageHeader("Позиция недоступна", ::goBack)
                        } else {
                            tabsState.SaveableStateProvider("product") {
                                ProductScreen(product, customer.cart, ::goBack, ::openCart, ::adjustCart, ::addToCart)
                            }
                        }
                    }
                    Screen.Checkout -> tabsState.SaveableStateProvider("checkout") {
                        CheckoutScreen(customer, ::goBack, { cardDialog = true }, ::openLocation) { time, payment, cup, points ->
                            val order = store.placeOrder(time, payment, cup, points, cartComment)
                            if (order == null) {
                                notice("Проверьте время и способ оплаты")
                            } else {
                                cartComment = ""
                                tabsState.removeState("checkout")
                                openOrder(order, Screen.Orders)
                            }
                        }
                    }
                    Screen.Order -> {
                        val order = customer.orders.firstOrNull { it.id == orderId }
                        if (order == null) {
                            PageHeader("Заказ недоступен", ::goBack)
                        } else {
                            OrderScreen(order, ::goBack, { store.completeOrder(order.id) }, {
                                store.editCustomer { account ->
                                    account.copy(cart = order.lines.fold(account.cart) { cart, line -> cart.withLine(line) })
                                }
                                orderId = null
                                cartOrigin = Screen.Orders
                                screen = Screen.Cart
                            }, customer.demoCard, { cardDialog = true }, { amount ->
                                if (store.addTip(order.id, amount)) notice("Спасибо за демо-чаевые")
                            }, { store.simulateReady(order.id) })
                        }
                    }
                    Screen.Location -> LocationScreen(customer.table, ::goBack, {
                        setTable(null)
                        goBack()
                    }, { tablesFrom(Screen.Location) }, ::openMap)
                    Screen.CafeMap -> CafeMapScreen(::goBack, ::notice)
                    Screen.Tables -> tabsState.SaveableStateProvider("tables") {
                        TablesScreen(store, customer.table, ::goBack, { screen = Screen.Scan },
                            { setTable(null) }, ::notice, { requestSignIn(Screen.Tables) }, signedIn)
                    }
                    Screen.Scan -> TableScanScreen(::goBack) { table ->
                        setTable(table)
                        screen = if (tablesOrigin == Screen.Location) locationOrigin else tablesOrigin
                        notice("Следующий заказ · стол №$table")
                    }
                    Screen.Club -> ClubScreen(store, customer, ::goBack, {
                        if (signedIn) cardDialog = true else requestSignIn(Screen.Club)
                    }, ::notice)
                    Screen.Story -> LoyaltyStory(::goBack, ::openClub)
                    Screen.Onboarding -> OnboardingStory(customer.welcomeCupSteps,
                        { finishOnboarding(onboardingOrigin) }, { finishOnboarding(Screen.Menu) })
                }
            }
        }
    }
    if (cardDialog) {
        CardDialog(customer.demoCard, { cardDialog = false }) {
            store.editCustomer { it.copy(demoCard = !it.demoCard) }
            cardDialog = false
            notice(if (customer.demoCard) "Демо-карта удалена" else "Демо-карта добавлена")
        }
    }
}

@Composable
private fun CardDialog(linked: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (linked) "Демо-карта •• 4242" else "Добавить демо-карту?") },
        text = {
            Text(if (linked) "Карта используется для демонстрации оплаты, подарков и чаевых."
            else "Карта •• 4242 добавляется без ввода реквизитов. Деньги не списываются.")
        },
        confirmButton = { TextButton(onConfirm) { Text(if (linked) "Удалить карту" else "Добавить") } },
        dismissButton = { TextButton(onDismiss) { Text("Закрыть") } }
    )
}
