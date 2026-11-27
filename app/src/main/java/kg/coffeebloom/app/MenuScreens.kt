package kg.coffeebloom.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
                Photo("hero", Modifier.matchParentSize())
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
                    OutlinedTextField(input, { input = it.take(32); error = null },
                        Modifier.fillMaxWidth(), label = { Text("Номер телефона") },
                        placeholder = { Text("+996 555 123 456") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        isError = error != null, singleLine = true)
                    PrimaryButton("Продолжить", Modifier.fillMaxWidth()) {
                        val phone = normalizePhone(input)
                        if (phone == null) error = "Проверьте номер телефона" else pending = phone
                    }
                } else {
                    OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6); error = null },
                        Modifier.fillMaxWidth(), label = { Text("Шесть цифр") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = error != null, singleLine = true)
                    PrimaryButton("Войти", Modifier.fillMaxWidth(), code.length == 6) {
                        if (code == DEMO_SMS) pending?.let(store::signIn) else error = "Введите демо-код $DEMO_SMS"
                    }
                    TextButton({ pending = null; code = ""; error = null }) { Text("Изменить номер") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
internal fun MenuScreen(table: Int?, onProduct: (Product) -> Unit, onTables: () -> Unit) {
    var category by rememberSaveable { mutableStateOf(Category.All) }
    val rows = remember(category) {
        products.filter { category == Category.All || category == it.category }.chunked(2)
    }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyColumn(
        state = list, modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "hero") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(painterResource(R.drawable.bloom_icon), null, Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
                        Text("Coffee Bloom", fontFamily = DisplayFont, fontSize = 24.sp, color = Ink)
                    }
                    TextButton(onTables) { Text(table?.let { "Стол №$it" } ?: "Столики") }
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 280.dp).clip(RoundedCornerShape(24.dp)).background(Ink)) {
                    Photo("hero", Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        listOf(Color(0x102C2019), Color(0xE619110A)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("ПРЕДЗАКАЗ В КОФЕЙНЕ", color = Paper, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = 1.8.sp)
                        Heading("Кофе к вашему времени", color = Paper)
                        Text("Бишкек · ежедневно 08:00–20:00", color = Paper)
                        PrimaryButton("Выбрать напиток") { scope.launch { list.animateScrollToItem(1) } }
                    }
                }
            }
        }
        item(key = "categories") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Меню кофейни")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.entries.forEach { option -> OptionChip(option.title, category == option) { category = option } }
                }
            }
        }
        items(rows, key = { it.first().id }) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { product -> ProductCard(product, Modifier.weight(1f)) { onProduct(product) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ProductCard(product: Product, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(CardPaper)
        .clickable(role = Role.Button, onClick = onClick).padding(8.dp)) {
        Photo(product.id, Modifier.fillMaxWidth().aspectRatio(1.16f).clip(RoundedCornerShape(16.dp)))
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(product.name, color = Ink, fontFamily = DisplayFont, fontSize = 19.sp, lineHeight = 22.sp)
            Text(som(product.price), color = Clay, fontWeight = FontWeight.Bold)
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
    val selection = CartLine(product.id, DrinkOptions(large, milk, syrup, sugar), quantity)
    Column(Modifier.fillMaxSize()) {
        PageHeader("Меню", onBack)
        PageList(Modifier.weight(1f)) {
            item {
                Photo(product.id, Modifier.fillMaxWidth().height(224.dp).clip(RoundedCornerShape(24.dp)))
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Heading(product.name)
                    Quiet(product.description)
                }
            }
            if (product.isDrink) {
                item {
                    Panel {
                        Text("Объём", fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OptionChip(product.volume.toString() + " мл", !large) { large = false }
                            OptionChip((product.volume + 100).toString() + " мл · +40 сом", large) { large = true }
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
