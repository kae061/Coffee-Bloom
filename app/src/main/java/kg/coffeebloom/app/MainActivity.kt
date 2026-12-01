package kg.coffeebloom.app

import android.app.Application
import android.content.Intent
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
import androidx.compose.foundation.isSystemInDarkTheme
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
    internal val repository by lazy { BloomRepository(this) }
    internal val store by lazy { BloomStore(this) }
    internal val pilotOrders by lazy { PilotOrderClient(this) }
}

class MainActivity : ComponentActivity() {
    private var pendingWidgetIntent by mutableStateOf<Intent?>(null)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingWidgetIntent = if (savedInstanceState == null) intent else savedInstanceState.getParcelable("bloom_widget_intent")
        val bars = SystemBarStyle.dark(BackgroundColor.toArgb())
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val bloom = application as BloomApplication
        val store = bloom.store
        setContent {
            val motion = rememberSystemMotionEnabled()
            val dark = when(store.settings.theme) {
                BloomTheme.System -> isSystemInDarkTheme()
                BloomTheme.Light -> false
                BloomTheme.Dark -> true
            }
            val visualStyle = if(dark) AltDarkStyle else AltStyle
            SideEffect {
                val style = if (!dark) SystemBarStyle.light(visualStyle.Canvas.toArgb(), visualStyle.Canvas.toArgb())
                    else SystemBarStyle.dark(visualStyle.Canvas.toArgb())
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            CompositionLocalProvider(LocalBloomMotion provides motion, LocalBloomStyle provides visualStyle) {
                MaterialTheme(colorScheme = visualStyle.colors) {
                    BloomRoot(store, bloom.pilotOrders, pendingWidgetIntent) { handled ->
                        if (pendingWidgetIntent === handled) pendingWidgetIntent = null
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingWidgetIntent = intent
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable("bloom_widget_intent", pendingWidgetIntent)
    }
}

private enum class Screen { Menu, Search, Cart, Orders, Profile, ProfileInfo, SignIn, Product, Checkout, Order, Pilot, Location, CafeMap, Tables, Scan, Club, Favorites, Story, Onboarding, Settings, EditOrder }

@Composable
private fun BloomRoot(store: BloomStore, pilotOrders: PilotOrderClient, widgetIntent: Intent?, onWidgetHandled: (Intent) -> Unit) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context) { preloadCatalogPhotos(context) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (store.loaded) {
            BloomNavigation(store, pilotOrders, widgetIntent, onWidgetHandled)
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (store.loadError != null) Column(Modifier.padding(24.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(store.loadError.orEmpty())
                    TextButton(store::reload) { Text("Повторить") }
                } else CircularProgressIndicator(Modifier.size(32.dp))
            }
        }
    }
}

@Composable
private fun BloomNavigation(store: BloomStore, pilotOrders: PilotOrderClient, widgetIntent: Intent?, onWidgetHandled: (Intent) -> Unit) {
    val visualStyle = LocalBloomStyle.current
    val context = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(if (store.data.onboardingSeen) Screen.Menu else Screen.Onboarding) }
    var tabRoot by rememberSaveable { mutableStateOf(Screen.Menu) }
    var productOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var cartOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var pilotOrigin by rememberSaveable { mutableStateOf(Screen.Cart) }
    var pilotTracked by remember { mutableStateOf(pilotOrders.hasPendingOrder()) }
    DisposableEffect(pilotOrders) {
        val stop = pilotOrders.observeOrderChanges { pilotTracked = pilotOrders.hasPendingOrder() }
        onDispose(stop)
    }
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
    val alternative = store.designMode == UiDesignMode.EditorialAlt && screen != Screen.Onboarding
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
        tabsState.removeState("alt-product-${product.id}")
        productId = product.id
        productOrigin = screen
        screen = Screen.Product
    }
    fun openCart() {
        cartOrigin = screen
        screen = Screen.Cart
    }
    fun orderUsualDrink() {
        val usual = store.usualDrink ?: return
        addToCart(usual.copy(quantity = 1))
        if (screen != Screen.Cart) openCart()
    }
    LaunchedEffect(widgetIntent) {
        val incoming = widgetIntent ?: return@LaunchedEffect
        if (UsualDrinkWidget.consume(context, incoming, store)) {
            if (screen != Screen.Cart) screen = Screen.Menu
            orderUsualDrink()
        } else if (screen != Screen.Pilot &&
            incoming.getStringExtra(PILOT_NOTIFICATION_ORDER)?.let(pilotOrders::isTrackedOrder) == true) {
            pilotOrigin = screen
            screen = Screen.Pilot
        }
        onWidgetHandled(incoming)
    }
    fun openPilot() {
        pilotOrigin = screen
        screen = Screen.Pilot
    }
    fun pilotOrderPlaced(orderedCart: List<CartLine>, orderedComment: String) {
        val currentCart = store.data.customer?.cart ?: guestCart
        if (currentCart == orderedCart && cartComment.trim() == orderedComment.trim()) clearCart()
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
            Screen.Pilot -> {
                pilotTracked = pilotOrders.hasPendingOrder()
                pilotOrigin
            }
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
            Screen.Settings -> Screen.Profile
            Screen.EditOrder -> Screen.Order
            Screen.Favorites -> Screen.Menu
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
        Screen.ProfileInfo, Screen.Order, Screen.Pilot, Screen.Orders, Screen.Tables, Screen.Club)
    val entrance = remember(screen, alternative) { Animatable(0f) }
    val motionEnabled = altMotionEnabled()
    LaunchedEffect(entrance, motionEnabled) {
        if (!motionEnabled) entrance.snapTo(1f)
        else if (alternative) entrance.animateTo(1f, altSpring())
        else entrance.animateTo(1f, tween(if (sheet) 280 else 220, easing = FastOutSlowInEasing))
    }

    val showNotices = screen != Screen.Cart
    LaunchedEffect(showNotices) {
        if (!showNotices) noticeJob?.cancel()
    }
    BackHandler(screen != tabRoot && screen != Screen.Menu) { goBack() }
    Scaffold(
        containerColor = if (alternative) visualStyle.Canvas else BackgroundColor,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { if (showNotices) SnackbarHost(snack) },
        bottomBar = {
            if (!alternative && screen == Screen.Menu && (customer.cart.isNotEmpty() || activeOrder != null || pilotTracked)) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    val button = Modifier.widthIn(max = 576.dp).fillMaxWidth().height(56.dp)
                    if (customer.cart.isNotEmpty()) {
                        PrimaryButton("Корзина · ${som(customer.cart.sumOf(CartLine::price))}", button, onClick = ::openCart)
                    } else if (activeOrder != null) {
                        PrimaryButton("Заказ #${activeOrder.number}", button) { openOrder(activeOrder, Screen.Menu) }
                    }
                    if (pilotTracked) TextButton(::openPilot) { Text("Заказ в кофейне") }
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
                val renderScreen: @Composable () -> Unit = {
                when {
                    screen == Screen.Settings -> BloomSettingsScreen(store, ::goBack)
                    screen == Screen.EditOrder -> {
                        customer.orders.firstOrNull { it.id == orderId }?.let { order ->
                            OrderEditorScreen(order, ::goBack) { lines, comment ->
                                store.updateOrder(order.id, lines, comment)
                            }
                        }
                    }
                    screen == Screen.Pilot -> PilotOrderScreen(
                        pilotOrders, alternative, customer.cart, cartComment, ::goBack, ::pilotOrderPlaced
                    )
                    alternative && screen == Screen.Menu -> tabsState.SaveableStateProvider("alt-menu") {
                        val home: @Composable () -> Unit = {
                            AltHomeScreen(store, customer, ::openProduct,
                                { screen = Screen.Search }, ::openLocation, { screen = Screen.Profile }, ::openCart,
                                { setTable(null) }, ::orderUsualDrink)
                        }
                        if (pilotTracked) PilotOrderLink("Заказ в кофейне", ::openPilot, home)
                        else home()
                    }
                    alternative && screen == Screen.Search -> tabsState.SaveableStateProvider("alt-search") {
                        AltSearchScreen(store, customer, ::goBack, ::openProduct, ::openMap, { setTable(null) })
                    }
                    alternative && screen == Screen.Product -> {
                        productById[productId]?.let { product ->
                            tabsState.SaveableStateProvider("alt-product-${product.id}") {
                                AltCustomizerScreen(product, customer.cart, ::goBack, ::addToCart, ::openCart,
                                    store.usualDrink, store::toggleUsualDrink)
                            }
                        }
                    }
                    alternative && screen == Screen.Cart -> tabsState.SaveableStateProvider("alt-cart") {
                        PilotOrderLink("Заказ в пилотной кофейне", ::openPilot) {
                            AltCartScreen(customer, cartComment, { cartComment = it }, ::goBack, { screen = Screen.Menu },
                                ::openLocation, ::clearCart, ::adjustCart) {
                                if (signedIn) screen = Screen.Checkout else requestSignIn(Screen.Checkout)
                            }
                        }
                    }
                    alternative && screen == Screen.Checkout -> tabsState.SaveableStateProvider("alt-checkout") {
                        AltCheckoutScreen(customer, ::goBack, { cardDialog = true }, ::openLocation) { time, payment, cup, points ->
                            val order = store.placeOrder(time, payment, cup, points, cartComment)
                            if (order == null) notice("Проверьте время и способ оплаты") else {
                                cartComment = ""
                                tabsState.removeState("alt-checkout")
                                openOrder(order, Screen.Orders)
                            }
                        }
                    }
                    alternative && screen == Screen.Profile -> tabsState.SaveableStateProvider("alt-profile") {
                        AltProfileScreen(customer, phone,
                        { requestSignIn(Screen.Profile) }, { name -> store.editCustomer { it.copy(name = name) } },
                        { screen = Screen.Orders }, { tablesFrom(Screen.Profile) }, { cardDialog = true }, ::openClub,
                        ::openLocation, ::openInfo, { store.signOut() }, { screen = Screen.Settings })
                    }
                    alternative && screen == Screen.Orders -> tabsState.SaveableStateProvider("alt-orders") {
                        PilotOrderLink("Заказ в пилотной кофейне", ::openPilot) {
                            AltOrdersScreen(customer, signedIn, { openOrder(it, Screen.Orders) }, { screen = Screen.Menu },
                                { requestSignIn(Screen.Orders) })
                        }
                    }
                    alternative && screen == Screen.Favorites -> tabsState.SaveableStateProvider("alt-favorites") {
                        AltFavoritesScreen(store, customer, ::openProduct, ::openClub, { screen = Screen.Menu })
                    }
                    alternative && screen == Screen.CafeMap -> tabsState.SaveableStateProvider("alt-nearby") {
                        AltNearbyScreen(::goBack, ::notice)
                    }
                    else -> MaterialTheme(colorScheme = if (alternative) visualStyle.colors else bloomColors) {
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
                            onTables = { tablesFrom(Screen.Menu) },
                            usualDrink = store.usualDrink,
                            onOrderUsual = ::orderUsualDrink
                        )
                    }
                    Screen.Search -> tabsState.SaveableStateProvider("search") { SearchScreen(::goBack, ::openProduct) }
                    Screen.Cart -> tabsState.SaveableStateProvider("cart") {
                        PilotOrderLink("Заказ в пилотной кофейне", ::openPilot) {
                            CartScreen(customer, cartComment, { cartComment = it }, ::goBack, { screen = Screen.Menu },
                                ::openLocation, { openInfo(ProfileSection.Promo) }, ::clearCart, ::adjustCart) {
                                if (signedIn) screen = Screen.Checkout else requestSignIn(Screen.Checkout)
                            }
                        }
                    }
                    Screen.Orders -> tabsState.SaveableStateProvider("orders") {
                        PilotOrderLink("Заказ в пилотной кофейне", ::openPilot) {
                            OrdersScreen(customer.orders, { openOrder(it, Screen.Orders) }, { screen = Screen.Menu }, ::goBack)
                        }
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
                                ProductScreen(product, customer.cart, ::goBack, ::openCart, ::adjustCart, ::addToCart,
                                    store.usualDrink, store::toggleUsualDrink)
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
                            }, { store.simulateReady(order.id) }, { screen = Screen.EditOrder })
                        }
                    }
                    Screen.Pilot -> Unit
                    Screen.Settings, Screen.EditOrder -> Unit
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
                    Screen.Club, Screen.Favorites -> ClubScreen(store, customer, ::goBack, {
                        if (signedIn) cardDialog = true else requestSignIn(Screen.Club)
                    }, ::notice)
                    Screen.Story -> LoyaltyStory(::goBack, ::openClub)
                    Screen.Onboarding -> OnboardingStory(customer.welcomeCupSteps,
                        { finishOnboarding(onboardingOrigin) }, { finishOnboarding(Screen.Menu) })
                }
                }
                }
                }
                if (alternative) {
                    val tab = when (screen) {
                        Screen.Menu -> AltTab.Home
                        Screen.CafeMap -> AltTab.Nearby
                        Screen.Orders -> AltTab.Orders
                        Screen.Favorites -> AltTab.Favorites
                        Screen.Profile -> AltTab.Profile
                        else -> null
                    }
                    AltBloomShell(tab, customer, activeOrder, { selected ->
                        screen = when (selected) {
                            AltTab.Home -> Screen.Menu
                            AltTab.Nearby -> { mapOrigin = Screen.Menu; Screen.CafeMap }
                            AltTab.Orders -> Screen.Orders
                            AltTab.Favorites -> Screen.Favorites
                            AltTab.Profile -> Screen.Profile
                        }
                        tabRoot = screen
                    }, ::openCart, { openOrder(it, screen) }, renderScreen)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        if (screen == Screen.Menu || screen == Screen.Profile) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = Alignment.CenterEnd) {
                                DesignModeSwitch(false, store::toggleDesign)
                                TextButton({ screen = Screen.Settings }) { Text("Настройки") }
                            }
                        }
                        Box(Modifier.weight(1f)) { renderScreen() }
                    }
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
