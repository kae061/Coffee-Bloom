package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.createGraph
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private enum class Destination(val route: String, val argument: String? = null) {
    Menu("menu"), Search("search"), Cart("cart"), Orders("orders"), Profile("profile"),
    ProfileInfo("profile-info/{section}", "section"), SignIn("sign-in/{next}", "next"),
    Product("product/{productId}", "productId"), Checkout("checkout"), Order("order/{orderId}", "orderId"),
    Pilot("pilot"), Location("location"), CafeMap("nearby"), Tables("tables"), Scan("scan"),
    Club("club"), Favorites("favorites"), Story("story"), Onboarding("onboarding"), Settings("settings"),
    EditOrder("edit-order/{orderId}", "orderId");

    fun path(value: String? = null): String =
        argument?.let { route.replace("{$it}", Uri.encode(requireNotNull(value))) } ?: route
}

private val tabDestinations = mapOf(
    AltTab.Home to Destination.Menu, AltTab.Nearby to Destination.CafeMap, AltTab.Orders to Destination.Orders,
    AltTab.Favorites to Destination.Favorites, AltTab.Profile to Destination.Profile
)

@Composable
internal fun BloomRoot(store: BloomViewModel, ui: BloomUiState, pilotOrders: PilotOrderClient, widgetIntent: Intent?, onWidgetHandled: (Intent) -> Unit) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context) { preloadCatalogPhotos(context) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (val catalog = ui.catalog) {
            CatalogUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(32.dp))
            }
            is CatalogUiState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(catalog.message)
                    TextButton(store::reload) { Text("Повторить") }
                }
            }
            else -> BloomNavigation(store, ui, pilotOrders, widgetIntent, onWidgetHandled)
        }
    }
}

@Composable
private fun BloomNavigation(store: BloomViewModel, ui: BloomUiState, pilotOrders: PilotOrderClient, widgetIntent: Intent?, onWidgetHandled: (Intent) -> Unit) {
    val context = LocalContext.current
    val nav = rememberNavController()
    val current by nav.currentBackStackEntryAsState()
    val currentScreen = Destination.entries.firstOrNull { it.route == current?.destination?.route } ?: Destination.Menu
    var checkedOnboarding by rememberSaveable { mutableStateOf(false) }

    fun open(destination: Destination, argument: String? = null) {
        nav.navigate(destination.path(argument)) { launchSingleTop = true }
    }
    fun selectTab(destination: Destination) {
        nav.navigate(destination.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun home() {
        if (currentScreen != Destination.Menu) nav.popBackStack(Destination.Menu.route, inclusive = false)
    }
    LaunchedEffect(current != null) {
        if (current != null && !checkedOnboarding) {
            checkedOnboarding = true
            if (!ui.data.onboardingSeen && widgetIntent?.action != UsualDrinkWidget.ACTION_ORDER_USUAL &&
                widgetIntent?.hasExtra(PILOT_NOTIFICATION_ORDER) != true) open(Destination.Onboarding)
        }
    }
    var pilotTracked by remember { mutableStateOf(pilotOrders.hasPendingOrder()) }
    DisposableEffect(pilotOrders) {
        val stop = pilotOrders.observeOrderChanges { pilotTracked = pilotOrders.hasPendingOrder() }
        onDispose(stop)
    }
    var cardDialog by rememberSaveable { mutableStateOf(false) }
    var cartComment by rememberSaveable { mutableStateOf("") }
    var guestCart by rememberSaveable(stateSaver = Saver<List<CartLine>, String>(
        save = { Json.encodeToString(it) }, restore = { Json.decodeFromString<List<CartLine>>(it) }
    )) { mutableStateOf(emptyList()) }
    var guestTable by rememberSaveable { mutableStateOf<Int?>(null) }
    var guestModeSelected by rememberSaveable { mutableStateOf(false) }
    val phone = ui.data.phone
    val signedIn = ui.data.customer != null
    val alternative = ui.settings.designMode == UiDesignMode.EditorialAlt && currentScreen != Destination.Onboarding
    val customer = ui.data.customer ?: Customer(cart = guestCart, table = guestTable)
    val activeOrder = remember(customer.orders) { customer.orders.firstOrNull { !it.completed } }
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
        if ((ui.data.customer?.cart ?: guestCart).isEmpty()) cartComment = ""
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
    fun openProduct(product: Product) = open(Destination.Product, product.id)
    fun openCart() = open(Destination.Cart)
    fun orderUsualDrink() {
        val usual = ui.usualDrink ?: return
        addToCart(usual.copy(quantity = 1))
        if (currentScreen != Destination.Cart) openCart()
    }
    LaunchedEffect(widgetIntent, current != null) {
        if (current == null) return@LaunchedEffect
        val incoming = widgetIntent ?: return@LaunchedEffect
        if (UsualDrinkWidget.consume(context, incoming, ui.data.phone, ui.usualDrink, ui.settings.designMode)) {
            orderUsualDrink()
        } else if (currentScreen != Destination.Pilot &&
            incoming.getStringExtra(PILOT_NOTIFICATION_ORDER)?.let(pilotOrders::isTrackedOrder) == true) {
            open(Destination.Pilot)
        }
        onWidgetHandled(incoming)
    }
    fun openPilot() = open(Destination.Pilot)
    fun pilotOrderPlaced(orderedCart: List<CartLine>, orderedComment: String) {
        val currentCart = ui.data.customer?.cart ?: guestCart
        if (currentCart == orderedCart && cartComment.trim() == orderedComment.trim()) clearCart()
    }
    fun openLocation() = open(Destination.Location)
    fun openMap() = open(Destination.CafeMap)
    fun openOrder(order: Order) = open(Destination.Order, order.id)
    fun openPlacedOrder(order: Order) {
        nav.navigate(Destination.Orders.route) {
            popUpTo(Destination.Menu.route)
            launchSingleTop = true
        }
        openOrder(order)
    }
    fun openOnboarding() = open(Destination.Onboarding)
    fun openClub() = open(Destination.Club)
    fun requestSignIn(destination: Destination, section: ProfileSection? = null) {
        open(Destination.SignIn, if (section == null) destination.name else "${destination.name}:${section.name}")
    }
    fun openInfo(section: ProfileSection) {
        if (section == ProfileSection.Promo && !signedIn) requestSignIn(Destination.ProfileInfo, section)
        else open(Destination.ProfileInfo, section.name)
    }
    fun goBack() {
        if (currentScreen == Destination.Onboarding) store.finishOnboarding()
        if (nav.previousBackStackEntry != null) nav.popBackStack()
    }
    fun tablesFrom() = open(Destination.Tables)

    val renderDestination = rememberUpdatedState<@Composable (Destination, String?) -> Unit> { screen, argument ->
                val productId = argument.takeIf { screen == Destination.Product }
                val orderId = argument.takeIf { screen == Destination.Order || screen == Destination.EditOrder }
                val profileInfo = ProfileSection.entries.firstOrNull { it.name == argument } ?: ProfileSection.Loyalty
                if (screen == Destination.Menu) LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { store.refreshIfStale() }
                if (screen == Destination.CafeMap) LaunchedEffect(ui.apiOrigin) { store.loadVenues() }
                when {
                    screen == Destination.Settings -> BloomSettingsScreen(store, ::goBack)
                    screen == Destination.EditOrder -> {
                        customer.orders.firstOrNull { it.id == orderId }?.let { order ->
                            OrderEditorScreen(order, ::goBack) { lines, comment ->
                                store.updateOrder(order.id, lines, comment)
                            }
                        }
                    }
                    screen == Destination.Pilot -> PilotOrderScreen(
                        pilotOrders, alternative, customer.cart, cartComment, ::goBack, ::pilotOrderPlaced
                    )
                    screen == Destination.Menu && ui.catalog == CatalogUiState.Empty -> {
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("В меню пока нет доступных позиций")
                            TextButton(if (ui.apiOrigin == null) store::reload else store::syncMenu, enabled = !ui.syncing) {
                                Text(if (ui.syncing) "Обновляем…" else "Обновить")
                            }
                            ui.syncMessage?.let { Text(it) }
                        }
                    }
                    alternative && screen == Destination.Menu -> {
                        val home: @Composable () -> Unit = {
                            AltHomeScreen(store, customer, ::openProduct,
                                { open(Destination.Search) }, ::openLocation, { selectTab(Destination.Profile) }, ::openCart,
                                { setTable(null) }, ::orderUsualDrink)
                        }
                        if (pilotTracked) PilotOrderLink("Заказ в кофейне", ::openPilot, home)
                        else home()
                    }
                    alternative && screen == Destination.Search -> {
                        AltSearchScreen(store, customer, ::goBack, ::openProduct, ::openMap, { setTable(null) })
                    }
                    alternative && screen == Destination.Product -> {
                        productById[productId]?.let { product ->
                            run {
                                AltCustomizerScreen(product, customer.cart, ::goBack, ::addToCart, ::openCart,
                                    ui.usualDrink, store::toggleUsualDrink)
                            }
                        }
                    }
                    alternative && screen == Destination.Cart -> {
                        PilotOrderLink("Заказ в пилотной кофейне", ::openPilot) {
                            AltCartScreen(customer, cartComment, { cartComment = it }, ::goBack, ::home,
                                ::openLocation, ::clearCart, ::adjustCart) {
                                if (signedIn) open(Destination.Checkout) else requestSignIn(Destination.Checkout)
                            }
                        }
                    }
                    alternative && screen == Destination.Checkout -> {
                        AltCheckoutScreen(customer, ::goBack, { cardDialog = true }, ::openLocation) { time, payment, cup, points ->
                            val order = store.placeOrder(time, payment, cup, points, cartComment)
                            if (order == null) notice("Проверьте время и способ оплаты") else {
                                cartComment = ""

                                openPlacedOrder(order)
                            }
                        }
                    }
                    alternative && screen == Destination.Profile -> {
                        AltProfileScreen(customer, phone,
                        { requestSignIn(Destination.Profile) }, { name -> store.editCustomer { it.copy(name = name) } },
                        { selectTab(Destination.Orders) }, { tablesFrom() }, { cardDialog = true }, ::openClub,
                        ::openLocation, ::openInfo, { store.signOut() }, { open(Destination.Settings) })
                    }
                    alternative && screen == Destination.Orders -> {
                        PilotOrderLink("Заказ в пилотной кофейне", ::openPilot) {
                            AltOrdersScreen(customer, signedIn, ::openOrder, ::home,
                                { requestSignIn(Destination.Orders) })
                        }
                    }
                    screen == Destination.Favorites -> {
                        AltFavoritesScreen(store, customer, ::openProduct, ::openClub, ::home)
                    }
                    alternative && screen == Destination.CafeMap -> {
                        AltNearbyScreen(::goBack, ::notice, ui.venues, store::loadVenues)
                    }
                    else -> {
                    when (screen) {
                    Destination.Menu -> {
                        MenuScreen(
                            table = customer.table,
                            weather = ui.weather,
                            onProfile = { selectTab(Destination.Profile) },
                            onSearch = { open(Destination.Search) },
                            onProduct = ::openProduct,
                            onLocation = ::openLocation,
                            onCafeMap = ::openMap,
                            onClub = { open(Destination.Story) },
                            onOnboarding = ::openOnboarding,
                            onTables = { tablesFrom() },
                            usualDrink = ui.usualDrink,
                            onOrderUsual = ::orderUsualDrink
                        )
                    }
                    Destination.Search -> { SearchScreen(store, ::goBack, ::openProduct) }
                    Destination.Cart -> {
                        PilotOrderLink("Заказ в пилотной кофейне", ::openPilot) {
                            CartScreen(customer, cartComment, { cartComment = it }, ::goBack, ::home,
                                ::openLocation, { openInfo(ProfileSection.Promo) }, ::clearCart, ::adjustCart) {
                                if (signedIn) open(Destination.Checkout) else requestSignIn(Destination.Checkout)
                            }
                        }
                    }
                    Destination.Orders -> {
                        PilotOrderLink("Заказ в пилотной кофейне", ::openPilot) {
                            OrdersScreen(customer.orders, ::openOrder, ::home, ::goBack)
                        }
                    }
                    Destination.Profile -> ProfileScreen(customer, phone, ::goBack, { requestSignIn(Destination.Profile) },
                        { name -> store.editCustomer { it.copy(name = name) } }, { cardDialog = true },
                        { tablesFrom() }, ::openInfo, ::openLocation, ::openOnboarding,
                        { if (signedIn) selectTab(Destination.Orders) else requestSignIn(Destination.Orders) }, {
                            cartComment = ""
                            store.signOut()
                        })
                    Destination.ProfileInfo -> {
                        ProfileInfoScreen(profileInfo, signedIn, ::goBack, ::openClub,
                            { requestSignIn(Destination.ProfileInfo, profileInfo) }, store::redeemGift)
                    }
                    Destination.SignIn -> SignIn(::goBack) { number ->
                        val table = if (guestModeSelected) guestTable else ui.data.customers[number]?.table
                        store.signIn(number, guestCart, table)
                        guestCart = emptyList()
                        guestTable = null
                        guestModeSelected = false
                        val next = Destination.entries.firstOrNull { it.name == argument?.substringBefore(':') } ?: Destination.Profile
                        nav.popBackStack()
                        if (next.route != nav.currentDestination?.route) open(next, argument?.substringAfter(':', ""))
                    }
                    Destination.Product -> {
                        val product = productById[productId]
                        if (product == null) {
                            PageHeader("Позиция недоступна", ::goBack)
                        } else {
                            run {
                                ProductScreen(product, customer.cart, ::goBack, ::openCart, ::adjustCart, ::addToCart,
                                    ui.usualDrink, store::toggleUsualDrink)
                            }
                        }
                    }
                    Destination.Checkout -> {
                        CheckoutScreen(customer, ::goBack, { cardDialog = true }, ::openLocation) { time, payment, cup, points ->
                            val order = store.placeOrder(time, payment, cup, points, cartComment)
                            if (order == null) {
                                notice("Проверьте время и способ оплаты")
                            } else {
                                cartComment = ""

                                openPlacedOrder(order)
                            }
                        }
                    }
                    Destination.Order -> {
                        val order = customer.orders.firstOrNull { it.id == orderId }
                        if (order == null) {
                            PageHeader("Заказ недоступен", ::goBack)
                        } else {
                            OrderScreen(order, ::goBack, { store.completeOrder(order.id) }, {
                                store.editCustomer { account ->
                                    account.copy(cart = order.lines.fold(account.cart) { cart, line -> cart.withLine(line) })
                                }
                                selectTab(Destination.Orders)
                                openCart()
                            }, customer.demoCard, { cardDialog = true }, { amount ->
                                if (store.addTip(order.id, amount)) notice("Спасибо за демо-чаевые")
                            }, { store.simulateReady(order.id) }, { open(Destination.EditOrder, order.id) })
                        }
                    }
                    Destination.Pilot -> Unit
                    Destination.Settings, Destination.EditOrder -> Unit
                    Destination.Location -> LocationScreen(customer.table, ::goBack, {
                        setTable(null)
                        goBack()
                    }, { tablesFrom() }, ::openMap)
                    Destination.CafeMap -> CafeMapScreen(::goBack, ::notice, ui.venues, store::loadVenues)
                    Destination.Tables -> {
                        TablesScreen(store, customer.table, ::goBack, { open(Destination.Scan) },
                            { setTable(null) }, ::notice, { requestSignIn(Destination.Tables) }, signedIn)
                    }
                    Destination.Scan -> TableScanScreen(::goBack) { table ->
                        setTable(table)
                        nav.popBackStack(Destination.Tables.route, inclusive = true)
                        if (nav.currentDestination?.route == Destination.Location.route) nav.popBackStack()
                        notice("Следующий заказ · стол №$table")
                    }
                    Destination.Favorites -> Unit
                    Destination.Club -> ClubScreen(store, customer, ::goBack, {
                        if (signedIn) cardDialog = true else requestSignIn(Destination.Club)
                    }, ::notice)
                    Destination.Story -> LoyaltyStory(::goBack, ::openClub)
                    Destination.Onboarding -> OnboardingStory(customer.welcomeCupSteps,
                        ::goBack, { store.finishOnboarding(); home() })
                }
                }
                }
    }
    val graph = remember(nav) {
        nav.createGraph(startDestination = Destination.Menu.route) {
            Destination.entries.forEach { screen ->
                val arguments = screen.argument?.let { listOf(navArgument(it) { type = NavType.StringType }) }.orEmpty()
                composable(screen.route, arguments) { entry ->
                    renderDestination.value(screen, screen.argument?.let { entry.arguments?.getString(it) })
                }
            }
        }
    }

    val sheet = currentScreen in setOf(Destination.Search, Destination.Cart, Destination.SignIn, Destination.Product, Destination.Checkout,
        Destination.ProfileInfo, Destination.Order, Destination.Pilot, Destination.Orders, Destination.Tables, Destination.Club)
    val entrance = remember(currentScreen, alternative) { Animatable(0f) }
    val motionEnabled = altMotionEnabled()
    LaunchedEffect(entrance, motionEnabled) {
        if (!motionEnabled) entrance.snapTo(1f)
        else if (alternative) entrance.animateTo(1f, altSpring())
        else entrance.animateTo(1f, tween(if (sheet) 280 else 220, easing = FastOutSlowInEasing))
    }

    val wide = LocalConfiguration.current.screenWidthDp >= 720
    val showNotices = currentScreen != Destination.Cart
    LaunchedEffect(showNotices) {
        if (!showNotices) noticeJob?.cancel()
    }
    BackHandler(currentScreen == Destination.Onboarding) { goBack() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { if (showNotices) SnackbarHost(snack) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = if (wide && currentScreen in tabDestinations.values) 1120.dp else 600.dp).fillMaxSize().graphicsLayer {
                val remaining = 1f - entrance.value
                translationY = (if (sheet) 64.dp else 16.dp).toPx() * remaining
                alpha = 1f - .32f * remaining
            }) {
                val tab = tabDestinations.entries.firstOrNull { it.value == currentScreen }?.key
                AltBloomShell(tab, customer, activeOrder, { selected ->
                    tabDestinations[selected]?.let(::selectTab)
                }, ::openCart, ::openOrder) {
                    Column(Modifier.fillMaxSize()) {
                        if (!alternative && (currentScreen == Destination.Menu || currentScreen == Destination.Profile)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                                DesignModeSwitch(false, store::toggleDesign)
                                TextButton({ open(Destination.Settings) }) { Text("Настройки") }
                            }
                        }
                        CompositionLocalProvider(LocalBloomWide provides if (wide) 3 else 2) {
                            NavHost(nav, graph, modifier = Modifier.weight(1f),
                                enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None })
                        }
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
