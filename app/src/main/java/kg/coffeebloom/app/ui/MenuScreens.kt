package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
internal fun SignIn(onClose: () -> Unit, onSignIn: (String) -> Unit) {
    val palette = MaterialTheme.colorScheme
    var phone by rememberSaveable { mutableStateOf("") }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val number = normalizePhone(phone)
    fun submit() {
        val target = pending
        if (target == null && number != null) {
            error = null
            pending = number
        } else if (target != null && code == DEMO_SMS) {
            keyboard?.hide()
            onSignIn(target)
        } else {
            error = if (target == null) "Проверь номер телефона" else "Проверь код или используй демо-код"
        }
    }
    Column(Modifier.bloomSheet().imePadding()) {
        SheetHeader("", onClose)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(32.dp))
            Text(if (pending == null) "Войти или зарегистрироваться" else "Код подтверждения",
                color = palette.onSurface, fontSize = 28.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(if (pending == null) "Вход нужен, чтобы оформить заказ и сохранить бонусы." else "Код подтверждения для $pending",
                color = palette.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if (pending == null) {
                TextField(phone, { input ->
                    phone = input.filterIndexed { index, char -> char in '0'..'9' || (index == 0 && char == '+') }.take(17)
                    error = null
                }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Номер телефона") },
                    placeholder = { Text("555 123 456") }, singleLine = true, isError = error != null,
                    supportingText = error?.let { message -> { Text(message) } },
                    visualTransformation = formattedPhone,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    colors = signInFieldColors(), shape = RoundedCornerShape(16.dp))
                TextButton({
                    phone = DEMO_PHONE
                    pending = DEMO_PHONE
                    code = DEMO_SMS
                    error = null
                    keyboard?.hide()
                    onSignIn(DEMO_PHONE)
                }) { Text("Войти с демо-номером и кодом") }
            } else {
                TextField(code, { code = it.filter(Char::isDigit).take(6); error = null },
                    Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Шесть цифр") }, singleLine = true, isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    colors = signInFieldColors(), shape = RoundedCornerShape(16.dp))
                TextButton({
                    code = DEMO_SMS
                    error = null
                    keyboard?.hide()
                    pending?.let(onSignIn)
                }) { Text("Подставить демо-код и войти") }
                TextButton({ pending = null; code = ""; error = null }) { Text("Изменить номер") }
            }
        }
        Text("Демо-режим · SMS не отправляется", Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 16.dp),
            color = palette.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 12.sp)
        PrimaryButton(if (pending == null) "Получить код" else "Войти",
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(56.dp),
            if (pending == null) number != null else code.length == 6, ::submit)
    }
    LaunchedEffect(pending) { focus.requestFocus() }
}

@Composable
private fun signInFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    errorContainerColor = MaterialTheme.colorScheme.errorContainer,
    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
    errorIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
)

private val formattedPhone = VisualTransformation { input ->
    val raw = input.text
    val prefixLength = when {
        raw.startsWith("+996") -> 4
        raw.startsWith("00996") -> 5
        raw.startsWith("996") && raw.length > 9 -> 3
        raw.startsWith("+") || raw.startsWith("0") -> 1
        else -> 0
    }
    val original = IntArray(raw.length + 1)
    val reverse = mutableListOf(0)
    val formatted = buildString {
        raw.forEachIndexed { index, char ->
            if (index > 0 && index >= prefixLength && (index - prefixLength) % 3 == 0 &&
                (index > prefixLength || prefixLength > 1)) {
                append(' ')
                reverse.add(index)
            }
            original[index] = length
            append(char)
            reverse.add(index + 1)
        }
        original[raw.length] = length
    }
    TransformedText(AnnotatedString(formatted), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = original[offset]
        override fun transformedToOriginal(offset: Int) = reverse[offset]
    })
}

private val featured get() = listOf("cappuccino", "latte", "croissant", "matcha").mapNotNull(productById::get).filter { it.available }
private val catalogGroups get() = listOf("Хиты продаж" to featured) +
    Category.entries.filter { it != Category.All }.map { category ->
        category.title to products.filter { it.available && it.category == category }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MenuScreen(
    weather: Int? = null,
    table: Int?,
    onProfile: () -> Unit,
    onSearch: () -> Unit,
    onProduct: (Product) -> Unit,
    onLocation: () -> Unit,
    onCafeMap: () -> Unit,
    onClub: () -> Unit,
    onOnboarding: () -> Unit,
    onTables: () -> Unit,
    usualDrink: CartLine?,
    onOrderUsual: () -> Unit
) {
    val grid = rememberLazyGridState()
    val chips = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val categoryBarHeight = with(LocalDensity.current) { 56.dp.roundToPx() }
    val sectionStarts = remember {
        catalogGroups.runningFold(3) { start, (_, group) -> start + 1 + group.size }.dropLast(1)
    }
    val currentSection by remember(grid, categoryBarHeight) {
        derivedStateOf(structuralEqualityPolicy()) {
            val first = grid.firstVisibleItemIndex
            val header = grid.layoutInfo.visibleItemsInfo.lastOrNull { it.index in sectionStarts && it.offset.y <= categoryBarHeight + 1 }
            val anchor = maxOf(first, header?.index ?: 3)
            sectionStarts.indexOfLast { it <= anchor }.coerceAtLeast(0)
        }
    }
    fun selectSection(index: Int) {
        scope.launch { grid.animateScrollToItem(sectionStarts[index], -categoryBarHeight) }
    }
    LaunchedEffect(currentSection) {
        val selected = currentSection + 1
        if (chips.layoutInfo.visibleItemsInfo.none { it.index == selected }) chips.animateScrollToItem(selected)
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
            IconButton(onProfile, Modifier.align(Alignment.CenterStart),
                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Icon(Icons.Filled.Person, contentDescription = "Профиль")
            }
            Column(Modifier.align(Alignment.Center).clip(CircleShape).clickable(onClick = onLocation)
                .padding(horizontal = 18.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(table?.let { "К столику №$it" } ?: "С собой", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Coffee Bloom · Бишкек", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                    Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Box(Modifier.fillMaxSize().clipToBounds()) {
            LazyVerticalGrid(columns = GridCells.Fixed(2), state = grid, modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                item("stories", span = { GridItemSpan(maxLineSpan) }, contentType = "stories") {
                    LazyRow(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(top = 24.dp, bottom = 40.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item("welcome", "story") { StoryCard("Знакомство", "hero", onOnboarding) }
                        item("club", "story") { StoryCard("Лояльность", "cheesecake", onClub) }
                        item("popular", "story") { StoryCard("Хиты продаж", "latte") { selectSection(0) } }
                        item("tables", "story") { StoryCard("Столики", "cappuccino", onTables) }
                    }
                }
                item("welcome", span = { GridItemSpan(maxLineSpan) }, contentType = "welcome") {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 16.dp)) {
                        val hour = java.time.ZonedDateTime.now(shopZone).hour
                        Text(when (hour) { in 5..11 -> "Доброе утро!"; in 12..17 -> "Добрый день!"; else -> "Добрый вечер!" },
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 18.sp)
                        Text("Проголодались?", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp)
                        Spacer(Modifier.height(16.dp))
                        if (usualDrink != null) {
                            UsualDrinkCard(usualDrink, onOrderUsual)
                            Spacer(Modifier.height(16.dp))
                        }
                        WeatherRecommendation(weather, onProduct)
                        TextButton(onCafeMap) { Text("Карта кофеен Бишкека →") }
                    }
                }
                item("categories", span = { GridItemSpan(maxLineSpan) }, contentType = "categories") {
                    Spacer(Modifier.height(56.dp))
                }
                catalogGroups.forEach { (title, group) ->
                    item("$title:header", span = { GridItemSpan(maxLineSpan) }, contentType = "section") {
                        Text(title, Modifier.fillMaxWidth().padding(start = 12.dp, top = 24.dp, bottom = 16.dp),
                            fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    }
                    itemsIndexed(group, key = { _, product -> "$title:${product.id}" },
                        span = { index, _ -> GridItemSpan(if (wideProduct(index, group.size)) maxLineSpan else 1) },
                        contentType = { index, _ -> if (wideProduct(index, group.size)) "wide" else "tile" }) { index, product ->
                        val wide = wideProduct(index, group.size)
                        val start = if (wide || index % 2 == 1) 12.dp else 4.dp
                        val end = if (wide || index % 2 == 0) 12.dp else 4.dp
                        CatalogCard(product, wide, Modifier.fillMaxWidth().padding(start = start, end = end, bottom = 8.dp)) {
                            onProduct(product)
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.TopCenter).graphicsLayer {
                val layout = grid.layoutInfo
                val offset = layout.visibleItemsInfo.firstOrNull { it.key == "categories" }?.offset?.y
                translationY = when {
                    layout.totalItemsCount == 0 -> size.height * 32f
                    offset != null -> offset.coerceAtLeast(0).toFloat()
                    grid.firstVisibleItemIndex >= 2 -> 0f
                    else -> layout.viewportEndOffset.toFloat()
                }
            }) {
                CatalogCategories(chips, currentSection, onSearch, ::selectSection, Modifier.padding(horizontal = 12.dp))
            }
        }
    }
}

private fun wideProduct(index: Int, size: Int) = index == 0 || (index == size - 1 && index % 2 == 1)

@Composable
private fun CatalogCategories(
    state: LazyListState, selected: Int, onSearch: () -> Unit, onSelect: (Int) -> Unit, modifier: Modifier = Modifier
) {
    LazyRow(Modifier.fillMaxWidth().height(56.dp).background(MaterialTheme.colorScheme.surfaceVariant).then(modifier),
        state = state, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        item("search", "action") {
            IconButton(onSearch, Modifier.size(40.dp), colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Icon(Icons.Filled.Search, "Поиск по меню")
            }
        }
        items(catalogGroups.size, key = { catalogGroups[it].first }, contentType = { "category" }) { index ->
            OptionChip(catalogGroups[index].first, index == selected) { onSelect(index) }
        }
    }
}

@Composable
private fun StoryCard(title: String, photo: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(Modifier.size(108.dp, 124.dp).pressScale(interaction).clip(RoundedCornerShape(32.dp))
        .background(MaterialTheme.colorScheme.surface).clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, onClick = onClick)) {
        Photo(photo, Modifier.matchParentSize())
        Text(title, Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f)).padding(8.dp),
            color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CatalogRow(row: List<Product>, onProduct: (Product) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { product ->
            CatalogCard(product, row.size == 1, Modifier.weight(1f)) { onProduct(product) }
        }
    }
}

@Composable
private fun CatalogCard(product: Product, wide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val card = modifier.height(if (wide) 148.dp else 268.dp)
        .pressScale(interaction).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface)
        .clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current,
            role = Role.Button, onClick = onClick).padding(12.dp)
    if (wide) {
        Row(card, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Photo(product.id, Modifier.weight(0.43f).fillMaxHeight().clip(RoundedCornerShape(16.dp)))
            CatalogCardDetails(product, Modifier.weight(0.57f).fillMaxHeight(), onClick)
        }
    } else {
        Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Photo(product.id, Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(16.dp)))
            CatalogCardDetails(product, Modifier.weight(1f).fillMaxWidth(), onClick)
        }
    }
}

@Composable
private fun CatalogCardDetails(product: Product, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier) {
        Text(product.name, color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (product.isDrink) Text("${product.volume} мл", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (product.isDrink) "от ${som(product.price)}" else som(product.price),
                Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick, Modifier.size(40.dp), colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Icon(Icons.Filled.ShoppingCart, "Выбрать ${product.name}", Modifier.size(21.dp))
            }
        }
    }
}

@Composable
internal fun SearchScreen(store: BloomViewModel, onClose: () -> Unit, onProduct: (Product) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var preferences by rememberSaveable(stateSaver = MenuPreferences.saver) { mutableStateOf(MenuPreferences()) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val search = rememberCatalogSearch(store, query)
    val terms = search.term.split(Regex("[\\s\\p{Pd}]+")).filter(String::isNotEmpty)
    val searching = terms.isNotEmpty() || preferences.count > 0
    val results = if (!searching) emptyList() else products.filter { product ->
        product.available && preferences.matches(product) &&
            (search.serverMatches?.contains(product.id) ?: terms.all { term ->
                "${product.name} ${product.description}".contains(term, ignoreCase = true)
            })
    }
    Column(Modifier.bloomSheet().imePadding()) {
        SheetHeader("Поиск по меню", onClose)
        TextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)
            .focusRequester(focus), singleLine = true, placeholder = { Text("Название блюда") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Очистить поиск") }
            },
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent))
        LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
            item("search-filters") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    OptionChip(
                        label = if (preferences.count > 0) "Фильтры · ${preferences.count}" else "Фильтры",
                        selected = showFilters || preferences.count > 0
                    ) {
                        showFilters = !showFilters
                        keyboard?.hide()
                    }
                    if (showFilters) {
                        Column(Modifier.fillMaxWidth().padding(top = 8.dp)
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(16.dp)) {
                            MenuPreferenceFields(preferences) { preferences = it }
                            if (preferences.count > 0) {
                                TextButton({ preferences = MenuPreferences() }) { Text("Сбросить фильтры") }
                            }
                        }
                    }
                }
            }
            if (results.isEmpty()) item("search-empty") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (searching) "Ничего не найдено" else "Введите название блюда или выберите фильтры",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    if (searching) {
                        TextButton({ query = ""; preferences = MenuPreferences() }) { Text("Сбросить поиск") }
                    }
                }
            } else {
                items(results, key = Product::id, contentType = { "search-product" }) { product ->
                    CatalogRow(listOf(product)) { store.rememberSearch(query); onProduct(it) }
                }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
internal fun ProductScreen(
    product: Product, cart: List<CartLine>, onBack: () -> Unit, onCart: () -> Unit,
    onAdjust: (String, Int) -> Unit, onAdd: (CartLine) -> Unit,
    usualDrink: CartLine?, onSaveUsual: (CartLine) -> Unit
) {
    var large by rememberSaveable { mutableStateOf(false) }
    var milk by rememberSaveable { mutableStateOf(Milk.Regular) }
    var syrup by rememberSaveable { mutableStateOf(Syrup.None) }
    var sugar by rememberSaveable { mutableIntStateOf(0) }
    var quantity by rememberSaveable { mutableIntStateOf(1) }
    val selection = CartLine(product.id, DrinkOptions(large, milk, syrup, sugar), quantity)
    val context = LocalContext.current
    Column(Modifier.bloomSheet()) {
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize()) {
                item("product-photo", "photo") {
                    Box(Modifier.fillMaxWidth().height(360.dp)) {
                        Photo(product.id, Modifier.matchParentSize())
                        if (product.isDrink) {
                            Text("${selection.volume} мл", Modifier.align(Alignment.BottomEnd)
                                .padding(16.dp).background(MaterialTheme.colorScheme.surface, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
                        }
                    }
                }
                item("product-details", "description") {
                    Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 16.dp)) {
                        Text(product.name, color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
                        Text(product.details, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp, lineHeight = 21.sp)
                    }
                }
                if (product.isDrink) {
                    if (product.hasMilk) item("milk", "options") {
                        ProductOptions("Молоко", Milk.entries.map { it.title to it.extra }, milk.ordinal) { milk = Milk.entries[it] }
                    }
                    item("volume", "options") {
                        ProductOptions("Объём", listOf("${product.volume} мл" to 0, "${product.largeVolume} мл" to 40),
                            if (large) 1 else 0) { large = it == 1 }
                    }
                    item("syrup", "options") {
                        ProductOptions("Сироп", Syrup.entries.map { it.title to it.extra }, syrup.ordinal) { syrup = Syrup.entries[it] }
                    }
                    item("sugar", "options") {
                        ProductOptions("Сахар", listOf("Без сахара", "1 порция", "2 порции", "3 порции").map { it to 0 }, sugar) { sugar = it }
                    }
                }
            }
            SheetHeader("", onBack) {
                IconButton({
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "${product.name} · Coffee Bloom")
                    }
                    context.startActivity(Intent.createChooser(send, null))
                }, colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Icon(Icons.Filled.Share, "Поделиться")
                }
            }
        }
        val cartQuantity = cart.firstOrNull { it.key == selection.key }?.quantity ?: 0
        if (product.isDrink) {
            TextButton({ onSaveUsual(selection) }, Modifier.align(Alignment.CenterHorizontally)) {
                Text(if (usualDrink?.key == selection.key) "Убрать из «Мой обычный»" else "Сохранить как «Мой обычный»")
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cartQuantity > 0) {
                PrimaryButton("$cartQuantity шт · ${som(selection.unitPrice * cartQuantity)}", Modifier.weight(1.08f).height(56.dp), onClick = onCart)
            }
            Box(Modifier.weight(1f).height(56.dp).background(MaterialTheme.colorScheme.surface, CircleShape), contentAlignment = Alignment.Center) {
                Quantity(if (cartQuantity > 0) cartQuantity else quantity, {
                    if (cartQuantity > 0) onAdjust(selection.key, it - cartQuantity) else quantity = it
                }, removable = cartQuantity > 0)
            }
            if (cartQuantity == 0) {
                PrimaryButton("В корзину · ${som(selection.price)}", Modifier.weight(1.08f).height(56.dp)) { onAdd(selection) }
            }
        }
    }
}

@Composable
private fun ProductOptions(title: String, options: List<Pair<String, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
        .clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp).selectableGroup()) {
        Text(title, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
        options.forEachIndexed { index, (label, extra) ->
            if (index != 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp)
                .selectable(selected == index, role = Role.RadioButton, onClick = { onSelect(index) }),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
                    Text(if (extra == 0) som(0) else "+ ${som(extra)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                RadioButton(selected == index, onClick = null)
            }
        }
    }
}
