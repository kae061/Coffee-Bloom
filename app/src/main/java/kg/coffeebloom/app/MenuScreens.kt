package kg.coffeebloom.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
internal fun SignIn(store: BloomStore) {
    var input by rememberSaveable { mutableStateOf("") }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    PageList(Modifier.imePadding()) {
        item {
            Box(Modifier.fillMaxWidth().height(232.dp).clip(RoundedCornerShape(24.dp))) {
                Photo("hero", Modifier.matchParentSize(), placeholder = Ink)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0xD92C2019)))))
                Column(Modifier.align(Alignment.BottomStart).padding(24.dp)) {
                    Text("COFFEE BLOOM", color = Paper, letterSpacing = 2.sp, fontSize = 12.sp)
                    Heading("Кофе без очереди", color = Paper)
                }
            }
        }
        item {
            Panel {
                SectionTitle(if (pending == null) "Вход по номеру" else "Код подтверждения")
                Quiet(if (pending == null) "Демо-режим · SMS не отправляется." else "Номер $pending · демо-код $DEMO_SMS")
                if (pending == null) {
                    PhoneField(
                        value = input,
                        onValueChange = {
                            input = it
                            error = null
                        },
                        label = "Номер телефона",
                        error = error
                    )
                    PrimaryButton("Продолжить", Modifier.fillMaxWidth()) {
                        val phone = normalizePhone(input)
                        if (phone == null) error = "Проверьте номер телефона" else pending = phone
                    }
                } else {
                    OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6); error = null },
                        Modifier.fillMaxWidth(), label = { Text("Шесть цифр") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { error?.let { Text(it) } },
                        shape = RoundedCornerShape(16.dp), isError = error != null, singleLine = true)
                    PrimaryButton("Войти", Modifier.fillMaxWidth(), code.length == 6) {
                        if (code == DEMO_SMS) pending?.let(store::signIn) else error = "Введите демо-код $DEMO_SMS"
                    }
                    TextButton({ pending = null; code = ""; error = null }) { Text("Изменить номер") }
                }
            }
        }
    }
}

@Composable
internal fun MenuScreen(table: Int?, onProduct: (Product) -> Unit, onTables: () -> Unit) {
    var category by rememberSaveable { mutableStateOf(Category.All) }
    val intro by rememberEntrance(420)
    val visibleProducts = remember(category) {
        if (category == Category.All) products else products.filter { it.category == category }
    }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = grid, modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "hero", span = { GridItemSpan(maxLineSpan) }, contentType = "hero") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(painterResource(R.drawable.bloom_icon), null, Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
                        Text("Coffee Bloom", fontFamily = DisplayFont, fontSize = 24.sp, color = Ink)
                    }
                    TextButton(onTables) { Text(table?.let { "Стол №$it" } ?: "Столики") }
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 280.dp).clip(RoundedCornerShape(24.dp))) {
                    Photo("hero", Modifier.matchParentSize(), placeholder = Ink)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        listOf(Color(0x102C2019), Color(0xE619110A)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.reveal { intro }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("ПРЕДЗАКАЗ В КОФЕЙНЕ", color = Paper, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                letterSpacing = 1.8.sp)
                            Heading("Кофе к вашему времени", color = Paper)
                        }
                        Column(Modifier.reveal(startAt = 0.24f) { intro }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Бишкек · ежедневно 08:00–20:00", color = Paper)
                            PrimaryButton("Выбрать напиток") { scope.launch { grid.animateScrollToItem(1) } }
                        }
                    }
                }
            }
        }
        item(key = "categories", span = { GridItemSpan(maxLineSpan) }, contentType = "categories") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SectionTitle("Меню кофейни")
                    HorizontalDivider(Modifier.weight(1f), color = Line)
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.entries.forEach { option -> OptionChip(option.title, category == option) { category = option } }
                }
            }
        }
        items(visibleProducts, key = Product::id, contentType = { "product" }) { product ->
            ProductCard(
                product,
                Modifier.animateItem(
                    fadeInSpec = tween(durationMillis = 190, easing = LinearOutSlowInEasing),
                    placementSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    fadeOutSpec = null
                )
            ) { onProduct(product) }
        }
    }
}

@Composable
private fun rememberEntrance(durationMillis: Int): State<Float> {
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(progress) {
        if (!played) {
            played = true
            progress.animateTo(1f, tween(durationMillis = durationMillis, easing = LinearOutSlowInEasing))
        }
    }
    return progress.asState()
}

private fun Modifier.reveal(startAt: Float = 0f, progress: () -> Float): Modifier = graphicsLayer {
    val fraction = ((progress() - startAt) / (1f - startAt)).coerceIn(0f, 1f)
    translationY = 8.dp.toPx() * (1f - fraction)
    alpha = 0.8f + 0.2f * fraction
}

@Composable
private fun ProductCard(product: Product, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = tween(durationMillis = if (pressed) 90 else 150),
        label = "product press"
    )
    Column(modifier.fillMaxWidth()
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(RoundedCornerShape(24.dp)).background(CardPaper)
        .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
        .padding(8.dp)) {
        Photo(product.id, Modifier.fillMaxWidth().aspectRatio(1.16f).clip(RoundedCornerShape(16.dp)))
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(product.name, color = Ink, fontFamily = DisplayFont, fontSize = 19.sp, lineHeight = 22.sp)
            Text(
                product.description,
                color = Muted, style = MaterialTheme.typography.bodySmall,
                minLines = 2, maxLines = 3, overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(color = Line)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(som(product.price), Modifier.weight(1f), color = Clay, fontWeight = FontWeight.Bold)
                Box(Modifier.size(32.dp).background(Tint, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = Clay)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProductScreen(product: Product, onBack: () -> Unit, onAdd: (CartLine) -> Unit) {
    var large by rememberSaveable { mutableStateOf(false) }
    var milk by rememberSaveable { mutableStateOf(Milk.Regular) }
    var syrup by rememberSaveable { mutableStateOf(Syrup.None) }
    var sugar by rememberSaveable { mutableIntStateOf(0) }
    var quantity by rememberSaveable { mutableIntStateOf(1) }
    val intro by rememberEntrance(260)
    val selection = CartLine(product.id, DrinkOptions(large, milk, syrup, sugar), quantity)
    Column(Modifier.fillMaxSize()) {
        PageHeader("Меню", onBack)
        PageList(Modifier.weight(1f)) {
            item {
                Box(Modifier.fillMaxWidth().heightIn(min = 248.dp).clip(RoundedCornerShape(24.dp))) {
                    Photo(product.id, Modifier.matchParentSize(), placeholder = Ink)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0.2f to Color.Transparent,
                        0.62f to Ink.copy(alpha = 0.65f),
                        1f to Ink.copy(alpha = 0.96f)
                    )))
                    Column(
                        Modifier.align(Alignment.BottomStart).padding(24.dp).reveal { intro },
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(product.category.title, color = Paper, fontWeight = FontWeight.SemiBold)
                        Heading(product.name, color = Paper)
                    }
                }
            }
            item {
                Panel(Modifier.reveal(startAt = 0.16f) { intro }) {
                    SectionTitle(if (product.isDrink) "О напитке" else "О десерте")
                    Text(product.details, color = Ink, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (product.isDrink) {
                item {
                    Panel {
                        SectionTitle("Настройте напиток")
                        Text("Объём", fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OptionChip(product.volume.toString() + " мл", !large) { large = false }
                            OptionChip(product.largeVolume.toString() + " мл · +40 сом", large) { large = true }
                        }
                        if (product.hasMilk) {
                            Text("Молоко", fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Milk.entries.forEach { option ->
                                    OptionChip(option.title + if (option.extra > 0) " · +45 сом" else "", milk == option) { milk = option }
                                }
                            }
                        }
                        Text("Сироп", fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Syrup.entries.forEach { option ->
                                OptionChip(option.title + if (option.extra > 0) " · +30 сом" else "", syrup == option) { syrup = option }
                            }
                        }
                        Text("Сахар", fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Без сахара", "1 порция", "2 порции", "3 порции").forEachIndexed { index, label ->
                                OptionChip(label, sugar == index) { sugar = index }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = Line)
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Quantity(quantity, { quantity = it })
            PrimaryButton("Добавить · " + som(selection.price), Modifier.weight(1f)) { onAdd(selection) }
        }
    }
}
