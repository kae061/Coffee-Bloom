package kg.coffeebloom.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class BloomApplication : Application() {
    internal val store by lazy { BloomStore(this) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(Paper.toArgb(), Ink.toArgb())
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val store = (application as BloomApplication).store
        setContent {
            MaterialTheme(colorScheme = bloomColors) {
                BloomRoot(store)
            }
        }
    }
}

private enum class Screen { Menu, Cart, Orders, Profile, Product, Checkout, Order, Tables, Scan, Club }

private data class Tab(val screen: Screen, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Screen.Menu, "Меню", Icons.Filled.Home),
    Tab(Screen.Cart, "Корзина", Icons.Filled.ShoppingCart),
    Tab(Screen.Orders, "Заказы", Icons.AutoMirrored.Filled.List),
    Tab(Screen.Profile, "Профиль", Icons.Filled.Person)
)

@Composable
private fun BloomRoot(store: BloomStore) {
    val phone = store.data.phone
    val customer = store.data.customer
    Surface(Modifier.fillMaxSize(), color = Paper) {
        when {
            !store.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(32.dp))
            }
            phone == null || customer == null -> Box(
                Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter
            ) {
                Box(Modifier.widthIn(max = 600.dp).fillMaxWidth()) { SignIn(store) }
            }
            else -> key(phone) { SignedIn(store, phone, customer) }
        }
    }
}

@Composable
private fun SignedIn(store: BloomStore, phone: String, customer: Customer) {
    var screen by rememberSaveable { mutableStateOf(Screen.Menu) }
    var tablesOrigin by rememberSaveable { mutableStateOf(Screen.Menu) }
    var productId by rememberSaveable { mutableStateOf<String?>(null) }
    var orderId by rememberSaveable { mutableStateOf<String?>(null) }
    var cardDialog by rememberSaveable { mutableStateOf(false) }
    val tabsState = rememberSaveableStateHolder()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var noticeJob by remember { mutableStateOf<Job?>(null) }

    fun notice(text: String) {
        noticeJob?.cancel()
        noticeJob = scope.launch { snack.showSnackbar(text) }
    }
    fun goBack() {
        screen = when (screen) {
            Screen.Product -> {
                productId = null
                Screen.Menu
            }
            Screen.Checkout -> Screen.Cart
            Screen.Order -> {
                orderId = null
                Screen.Orders
            }
            Screen.Tables -> tablesOrigin
            Screen.Scan -> Screen.Tables
            Screen.Club -> Screen.Profile
            else -> Screen.Menu
        }
    }
    fun tablesFrom(origin: Screen) {
        tablesOrigin = origin
        screen = Screen.Tables
    }

    val showNotices = screen != Screen.Cart
    LaunchedEffect(showNotices) {
        if (!showNotices) noticeJob?.cancel()
    }
    BackHandler(screen != Screen.Menu) { goBack() }
    Scaffold(
        containerColor = Paper,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { if (showNotices) SnackbarHost(snack) },
        bottomBar = {
            if (tabs.any { it.screen == screen }) {
                BloomNav(screen, customer.cart.sumOf(CartLine::quantity)) { screen = it }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
                when (screen) {
                    Screen.Menu -> tabsState.SaveableStateProvider("menu") {
                        MenuScreen(customer.table, { productId = it.id; screen = Screen.Product }) { tablesFrom(Screen.Menu) }
                    }
                    Screen.Cart -> tabsState.SaveableStateProvider("cart") {
                        CartScreen(customer, { screen = Screen.Menu },
                            store::adjustCartQuantity, { screen = Screen.Checkout })
                    }
                    Screen.Orders -> tabsState.SaveableStateProvider("orders") {
                        OrdersScreen(customer.orders, { orderId = it.id; screen = Screen.Order }, { screen = Screen.Menu })
                    }
                    Screen.Profile -> ProfileScreen(customer, phone, { name -> store.editCustomer { it.copy(name = name) } },
                        { cardDialog = true }, { tablesFrom(Screen.Profile) }, { screen = Screen.Club }, store::signOut)
                    Screen.Product -> {
                        val product = productById[productId]
                        if (product == null) {
                            PageHeader("Позиция недоступна", ::goBack)
                        } else {
                            ProductScreen(product, ::goBack) { selection ->
                                store.editCustomer { it.copy(cart = it.cart.withLine(selection)) }
                                goBack()
                                notice("В корзине · " + selection.product.name)
                            }
                        }
                    }
                    Screen.Checkout -> CheckoutScreen(customer, ::goBack, { cardDialog = true }) { time, payment, cup, points ->
                        val order = store.placeOrder(time, payment, cup, points)
                        if (order == null) {
                            notice("Проверьте время и способ оплаты")
                        } else {
                            orderId = order.id
                            screen = Screen.Order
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
                                screen = Screen.Cart
                            }, customer.demoCard, { cardDialog = true }, { amount ->
                                if (store.addTip(order.id, amount)) notice("Спасибо за демо-чаевые")
                            }, { store.simulateReady(order.id) })
                        }
                    }
                    Screen.Tables -> TablesScreen(store, customer.table, ::goBack, { screen = Screen.Scan },
                        { store.editCustomer { it.copy(table = null) } }, ::notice)
                    Screen.Scan -> TableScanScreen(::goBack) { table ->
                        store.editCustomer { it.copy(table = table) }
                        screen = Screen.Menu
                        notice("Следующий заказ · стол №$table")
                    }
                    Screen.Club -> ClubScreen(store, customer, ::goBack, { cardDialog = true }, ::notice)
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
private fun BloomNav(screen: Screen, cartCount: Int, onSelect: (Screen) -> Unit) {
    Column(Modifier.fillMaxWidth().background(CardPaper)) {
        HorizontalDivider(color = Line)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            NavigationBar(
                Modifier.widthIn(max = 600.dp), containerColor = CardPaper, contentColor = Muted,
                tonalElevation = 0.dp
            ) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = screen == tab.screen,
                        onClick = { onSelect(tab.screen) },
                        icon = {
                            if (tab.screen == Screen.Cart && cartCount > 0) {
                                BadgedBox(badge = { Badge { Text(if (cartCount > 99) "99+" else cartCount.toString()) } }) {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            } else Icon(tab.icon, contentDescription = null)
                        },
                        label = { Text(tab.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Clay, selectedTextColor = Clay, indicatorColor = Tint,
                            unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                }
            }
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
