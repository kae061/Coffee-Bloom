package kg.coffeebloom.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kg.coffeebloom.app.*
import kg.coffeebloom.app.data.*
import kg.coffeebloom.app.worker.BloomBackground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

internal sealed interface CatalogUiState {
    data object Loading : CatalogUiState
    data class Error(val message: String) : CatalogUiState
    data object Empty : CatalogUiState
    data class Data(val products: List<Product>) : CatalogUiState
}

internal data class BloomUiState(
    val data: BloomData = BloomData(),
    val catalog: CatalogUiState = CatalogUiState.Loading,
    val settings: BloomSettings = BloomSettings(),
    val favorites: Set<String> = emptySet(),
    val syncing: Boolean = false,
    val syncMessage: String? = null,
    val syncFailed: Boolean = false,
    val saveError: String? = null,
    val lastSync: Long = 0,
    val apiOrigin: String? = null,
    val weather: Int? = null,
    val venues: WorkCafeData = WorkCafeData(WorkCafeStatus.NoServer)
) {
    val usualDrink: CartLine?
        get() = (if (data.phone == null) data.guestUsualDrink else data.customer?.usualDrink)
            ?.takeIf { productById[it.productId]?.isDrink == true }
}

@HiltViewModel
internal class BloomViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val repository: BloomStateRepository,
    private val preferences: BloomPreferences,
    private val catalogClient: PilotOrderClient,
    private val weatherRepository: WeatherRepository,
    private val venueRepository: VenueRepository
) : ViewModel() {
    private val scope = viewModelScope
    private val writes = Channel<BloomData>(Channel.CONFLATED)
    private val mutableState = MutableStateFlow(BloomUiState(lastSync = repository.lastSync, apiOrigin = catalogClient.savedOrigin))
    val state = mutableState.asStateFlow()
    private val data get() = state.value.data
    private val usualDrink get() = state.value.usualDrink
    private var catalogJob: Job? = null
    private var venueJob: Job? = null
    private var weatherJob: Job? = null
    private var lastSyncAttempt = 0L

    private fun updateState(change: (BloomUiState) -> BloomUiState) = mutableState.update(change)

    init {
        scope.launch {
            try {
                preferences.settings.collectLatest { settings ->
                    val previous = state.value.settings
                    updateState { it.copy(settings = settings) }
                    if (settings != previous) refreshWidget()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { settingsError() }
        }
        reload()
        scope.launch {
            for (snapshot in writes) {
                try {
                    repository.save(snapshot)
                    updateState { it.copy(saveError = null) }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    updateState { it.copy(saveError = "Не удалось сохранить изменения. Повторите в настройках.") }
                }
            }
        }
    }

    fun reload() {
        catalogJob?.cancel()
        updateState { it.copy(catalog = CatalogUiState.Loading) }
        catalogJob = scope.launch {
            try {
                val initial = repository.initialize()
                updateState { it.copy(data = initial) }
                repository.menu.collectLatest { rows ->
                    val products = rows.map(DrinkRecord::product)
                    CatalogState.items = products
                    val available = products.filter(Product::available)
                    val catalog = if (available.isEmpty()) CatalogUiState.Empty else CatalogUiState.Data(available)
                    updateState { it.copy(catalog = catalog, favorites = rows.filter(DrinkRecord::favorite).map { row -> row.id }.toSet()) }
                    refreshWidget()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                updateState { it.copy(catalog = CatalogUiState.Error("Не удалось открыть локальное меню.")) }
            }
        }
    }

    fun retrySave() { writes.trySend(data) }

    fun refreshIfStale() {
        if (catalogClient.savedOrigin != null &&
            System.currentTimeMillis() - maxOf(repository.lastSync, lastSyncAttempt) >= 5 * 60_000) {
            syncMenu()
        }
        if (weatherJob?.isActive != true) weatherJob = scope.launch {
            try {
                val temperature = weatherRepository.temperature()
                updateState { it.copy(weather = temperature) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* The recommendation also works without weather. */ }
        }
    }

    fun syncMenu() {
        if (state.value.syncing) return
        lastSyncAttempt = System.currentTimeMillis()
        updateState { it.copy(syncing = true, syncMessage = null, syncFailed = false) }
        scope.launch {
            try {
                val count = repository.syncCatalog()
                updateState { it.copy(lastSync = repository.lastSync, syncMessage = "Меню обновлено · $count позиций") }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                val message = if (error is IllegalStateException || error is IllegalArgumentException) error.message
                    else "Нет связи с сервером. Сохранённое меню доступно офлайн."
                updateState { it.copy(syncMessage = message, syncFailed = true) }
            } finally { updateState { it.copy(syncing = false) } }
        }
    }

    fun saveApiOrigin(input: String): Boolean {
        val valid = catalogClient.parseOrigin(input) ?: return false
        catalogClient.selectOrigin(valid)
        updateState { it.copy(apiOrigin = valid, venues = WorkCafeData(WorkCafeStatus.NoServer)) }
        return true
    }

    suspend fun searchCatalog(query: String): List<Product> = repository.searchCatalog(query)

    fun loadVenues() {
        venueJob?.cancel()
        val origin = catalogClient.savedOrigin
        if (origin == null) {
            updateState { it.copy(venues = WorkCafeData(WorkCafeStatus.NoServer)) }
            return
        }
        updateState { it.copy(venues = WorkCafeData(WorkCafeStatus.Loading)) }
        venueJob = scope.launch {
            try {
                val attributes = venueRepository.attributes(origin)
                updateState { it.copy(venues = WorkCafeData(WorkCafeStatus.Ready, attributes)) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { updateState { it.copy(venues = WorkCafeData(WorkCafeStatus.Unavailable)) } }
        }
    }

    private fun settingsError() {
        updateState { it.copy(saveError = "Не удалось сохранить настройки на устройстве.") }
    }

    private fun changeSettings(change: suspend () -> Unit) {
        scope.launch {
            try {
                change()
                updateState { it.copy(saveError = null) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { settingsError() }
        }
    }

    fun chooseTheme(theme: BloomTheme) = changeSettings { preferences.chooseTheme(theme) }
    fun toggleDesign() = changeSettings { preferences.toggleDesign() }
    fun clearSearchHistory() = changeSettings { preferences.clearSearchHistory() }
    fun rememberSearch(query: String) {
        val term = query.trim().take(80)
        if (term.isNotBlank()) changeSettings { preferences.rememberSearch(term) }
    }

    fun setMorning(value: Boolean) = changeSettings {
        preferences.setMorning(value)
        BloomBackground.configure(appContext, state.value.settings.copy(morningReminder = value))
    }

    fun setOrders(value: Boolean) = changeSettings {
        preferences.setOrders(value)
        BloomBackground.configure(appContext, state.value.settings.copy(orderReminders = value))
        if (value) data.customer?.orders?.filterNot(Order::completed)?.forEach { BloomBackground.scheduleOrder(appContext, it) }
    }

    fun setSync(value: Boolean) = changeSettings {
        preferences.setSync(value)
        BloomBackground.configure(appContext, state.value.settings.copy(backgroundSync = value))
    }

    fun toggleFavorite(id: String) {
        scope.launch {
            try {
                repository.setFavorite(id, id !in state.value.favorites)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { settingsError() }
        }
    }

    fun toggleUsualDrink(line: CartLine) {
        if (productById[line.productId]?.isDrink != true) return
        val selected = if (usualDrink?.key == line.key) null else line.copy(quantity = 1)
        if (data.phone == null) update(data.copy(guestUsualDrink = selected))
        else editCustomer { it.copy(usualDrink = selected) }
    }

    private fun refreshWidget() {
        UsualDrinkWidget.refresh(appContext, data.phone, usualDrink, state.value.settings.designMode)
    }

    private fun update(next: BloomData) {
        val previousPhone = data.phone
        val previousUsual = usualDrink
        updateState { it.copy(data = next) }
        writes.trySend(next)
        if (previousPhone != next.phone || previousUsual != usualDrink) {
            refreshWidget()
        }
    }

    fun editCustomer(change: (Customer) -> Customer) {
        val phone = data.phone ?: return
        val customer = data.customer ?: return
        update(data.copy(customers = data.customers + (phone to change(customer))))
    }

    fun signIn(phone: String, guestCart: List<CartLine>, table: Int?) {
        val account = data.customers[phone] ?: Customer()
        val customer = account.copy(cart = guestCart.fold(account.cart) { cart, line -> cart.withLine(line) },
            table = table)
        update(data.copy(phone = phone, customers = data.customers + (phone to customer)))
    }

    fun signOut() = update(data.copy(phone = null))

    fun finishOnboarding() {
        if (!data.onboardingSeen) update(data.copy(onboardingSeen = true))
    }

    fun adjustCartQuantity(lineKey: String, delta: Int) {
        editCustomer { it.copy(cart = it.cart.withQuantityChange(lineKey, delta)) }
    }

    fun placeOrder(pickup: Long?, payment: Payment, useCup: Boolean, usePoints: Boolean, comment: String): Order? {
        val customer = data.customer ?: return null
        if (customer.cart.isEmpty() || customer.cart.any { !it.product.available } ||
            (payment == Payment.DemoCard && !customer.demoCard)) return null
        val now = System.currentTimeMillis()
        val readyAt = if (customer.table != null) now + 5 * 60_000L else {
            if (pickup == null || pickup < now + 4 * 60_000L) return null
            pickup
        }
        val quote = customer.quote(useCup, usePoints)
        val order = Order(UUID.randomUUID().toString(), customer.cart.map { it.copy(basePrice = it.product.price) }, quote.total, readyAt,
            customer.table, earnedPoints = quote.earned, payment = payment, comment = comment.trim(),
            usedBenefits = quote.cupDiscount > 0 || quote.points > 0)
        editCustomer {
            it.copy(cart = emptyList(), orders = listOf(order) + it.orders,
                points = it.points - quote.points, cups = it.cups - if (quote.cupDiscount > 0) 1 else 0)
        }
        if (state.value.settings.orderReminders) BloomBackground.scheduleOrder(appContext, order)
        return order
    }

    fun updateOrder(id: String, lines: List<CartLine>, comment: String): Boolean {
        val order = data.customer?.orders?.firstOrNull { it.id == id } ?: return false
        if (!order.canEdit(System.currentTimeMillis()) || lines.isEmpty() || comment.length > 300 ||
            lines.any { it.quantity !in 1..99 || !it.product.available || it.options.sugar !in 0..3 ||
                (it.options.large && it.options.medium) || (!it.product.isDrink && it.options != DrinkOptions()) ||
                (!it.product.hasMilk && (it.options.milk != Milk.Regular || it.options.foam != FoamLevel.Regular)) }) return false
        val frozen = lines.map { it.copy(basePrice = it.product.price) }
        val total = frozen.sumOf(CartLine::price)
        editCustomer { customer -> customer.copy(orders = customer.orders.map {
            if (it.id == id) it.copy(lines = frozen, total = total, comment = comment.trim(), earnedPoints = total / 20) else it
        }) }
        return true
    }

    fun completeOrder(id: String) {
        val order = data.customer?.orders?.firstOrNull { it.id == id } ?: return
        if (order.completed || !order.isReady(System.currentTimeMillis())) return
        editCustomer { customer ->
            val advances = customer.welcomeCupSteps < WELCOME_CUP_STEPS && order.total > 0 &&
                order.lines.any { it.product.category == Category.Coffee }
            val steps = customer.welcomeCupSteps + if (advances) 1 else 0
            val welcomeCup = if (advances && steps == WELCOME_CUP_STEPS) 1 else 0
            customer.copy(points = customer.points + order.earnedPoints, cups = customer.cups + welcomeCup, welcomeCupSteps = steps,
                orders = customer.orders.map { if (it.id == id) it.copy(completed = true) else it })
        }
    }

    fun simulateReady(id: String) {
        editCustomer { customer ->
            customer.copy(orders = customer.orders.map { order ->
                if (order.id == id && !order.completed) order.copy(demoReady = true) else order
            })
        }
    }

    fun addTip(id: String, amount: Int): Boolean {
        val customer = data.customer ?: return false
        val order = customer.orders.firstOrNull { it.id == id } ?: return false
        if (!customer.demoCard || !order.completed || order.tip > 0 || amount !in listOf(50, 100, 150)) return false
        editCustomer { it.copy(orders = it.orders.map { item -> if (item.id == id) item.copy(tip = amount) else item }) }
        return true
    }

    fun book(table: Int, whenAt: Long): Boolean {
        val owner = data.phone ?: return false
        if (whenAt <= System.currentTimeMillis() || !data.isTableFree(table, whenAt)) return false
        update(data.copy(bookings = data.bookings + Booking(owner, table, whenAt)))
        return true
    }

    fun cancelBooking(booking: Booking) {
        if (booking.owner == data.phone) update(data.copy(bookings = data.bookings - booking))
    }

    fun buyPass(): Boolean {
        if (data.customer?.demoCard != true) return false
        editCustomer { it.copy(cups = it.cups + 5) }
        return true
    }

    fun buyGift(recipient: String): Gift? {
        val sender = data.phone ?: return null
        if (data.customer?.demoCard != true || sender == recipient) return null
        val gift = Gift(UUID.randomUUID().toString(), sender, recipient)
        update(data.copy(gifts = listOf(gift) + data.gifts))
        return gift
    }

    fun redeemGift(code: String): Boolean {
        val phone = data.phone ?: return false
        val gift = data.gifts.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) && it.recipient == phone && !it.used }
            ?: return false
        val customer = data.customers.getValue(phone)
        update(data.copy(
            customers = data.customers + (phone to customer.copy(cups = customer.cups + 1)),
            gifts = data.gifts.map { if (it.id == gift.id) it.copy(used = true) else it }
        ))
        return true
    }
}
