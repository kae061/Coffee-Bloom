package kg.coffeebloom.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AltCustomizerScreen(
    product: Product, cart: List<CartLine>, onBack: () -> Unit, onAdd: (CartLine) -> Unit, onCart: () -> Unit,
    usualDrink: CartLine?, onSaveUsual: (CartLine) -> Unit
) {
    val style = LocalBloomStyle.current
    var size by rememberSaveable(product.id) { mutableStateOf(CupSize.Small) }
    var milk by rememberSaveable(product.id) { mutableStateOf(Milk.Regular) }
    var syrup by rememberSaveable(product.id) { mutableStateOf(Syrup.None) }
    var sugar by rememberSaveable(product.id) { mutableIntStateOf(0) }
    var beans by rememberSaveable(product.id) { mutableStateOf(CoffeeBeans.House) }
    var foam by rememberSaveable(product.id) { mutableStateOf(FoamLevel.Regular) }
    val options = DrinkOptions(size == CupSize.Large, milk, syrup, sugar, beans, foam, size == CupSize.Medium)
    val line = CartLine(product.id, options)
    val added = cart.any { it.key == line.key }
    Column(Modifier.fillMaxSize()) {
        AltPageHeader(product.name, onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)) {
            item("preview") {
                AltEntrance(identity = product.id) {
                    Column(Modifier.fillMaxWidth().clip(style.Radius).background(style.Cream),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (product.isDrink) {
                            BloomCup(product, options, Modifier.fillMaxWidth().height(248.dp), interactive = true)
                        } else Photo(product.id, Modifier.fillMaxWidth().aspectRatio(1.3f))
                        Text(product.description, Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            color = style.Ink, fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
            item("details") {
                Text(product.details, color = style.Muted, fontSize = 16.sp, lineHeight = 24.sp)
                Text(product.calories?.let { "$it ккал · базовая порция" } ?: "Калорийность уточняйте у бариста",
                    Modifier.padding(top=8.dp),color=style.Muted,fontSize=14.sp)
            }
            if (product.isDrink) {
                item("size") {
                    BrewSection("Объём", "Выберите свою порцию") {
                        BrewChoices(CupSize.entries, size, {
                            val volume = DrinkOptions(large = it == CupSize.Large, medium = it == CupSize.Medium).volume(product)
                            "${it.title} · $volume мл" + if (it.extra > 0) " · +${it.extra} сом" else ""
                        }) { size = it }
                    }
                }
                if (product.hasMilk) item("milk") {
                    BrewSection("Молоко", "Обычное или растительное") {
                        BrewChoices(Milk.entries, milk, { it.title + if (it.extra > 0) " · +${it.extra} сом" else "" }) { milk = it }
                    }
                }
                item("syrup") {
                    BrewSection("Сироп", "Маленькая деталь, другой вкус") {
                        BrewChoices(Syrup.entries, syrup, { it.title + if (it.extra > 0) " · +${it.extra} сом" else "" }) { syrup = it }
                    }
                }
                item("sugar") {
                    BrewSection("Сахар", "Как вы любите") {
                        BrewChoices((0..3).toList(), sugar, { if (it == 0) "Без сахара" else "$it порц." }) { sugar = it }
                    }
                }
                if (product.category == Category.Coffee) item("beans") {
                    BrewSection("Кофейное зерно", "Основа вашего напитка") {
                        BrewChoices(CoffeeBeans.entries, beans, { it.title }) { beans = it }
                    }
                }
                if (product.hasMilk) item("foam") {
                    BrewSection("Пенка", "Финальный штрих") {
                        BrewChoices(FoamLevel.entries, foam, { it.title }) { foam = it }
                    }
                }
                item("usual") {
                    Row(Modifier.fillMaxWidth().clip(style.Radius).background(style.Well)
                        .altTap(selected = usualDrink?.key == line.key, onClick = { onSaveUsual(line) }).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AltIcon(AltGlyph.Heart, filled = usualDrink?.key == line.key)
                        Column(Modifier.weight(1f)) {
                            Text("Мой обычный", color = style.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(if (usualDrink?.key == line.key) "Сохранён · нажмите, чтобы убрать" else "Повторять этот вкус одним касанием",
                                color = style.Muted, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
        Surface(color = style.Surface, shadowElevation = 8.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
                .animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedVisibility(added) {
                    Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AltIcon(AltGlyph.Check, color = style.Emerald)
                        Text("Добавлено в корзину", color = style.Emerald, fontSize = 14.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (product.isDrink) "${line.volume} мл" else "Одна порция",
                            color = style.Muted, fontSize = 12.sp)
                        AnimatedContent(line.price, label = "drink price") { price ->
                            Text(som(price), color = style.Ink, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Button(onClick = {
                        if (added) onCart() else onAdd(line)
                    }, enabled = product.available, modifier = Modifier.weight(1.4f).heightIn(min = 56.dp), shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = style.Emerald)) {
                        Text(if (!product.available) "Нет в наличии" else if (added) "В корзину" else "Добавить", fontSize = 16.sp)
                        Spacer(Modifier.width(8.dp))
                        AltIcon(if (added) AltGlyph.Arrow else AltGlyph.Plus, color = style.OnEmerald)
                    }
                }
            }
        }
    }
}

@Composable
private fun BrewSection(title: String, subtitle: String, content: @Composable () -> Unit) {
    val style = LocalBloomStyle.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = style.Ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = style.Muted, fontSize = 14.sp)
        }
        content()
    }
}

@Composable
private fun <T> BrewChoices(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { option -> AltChip(label(option), option == selected) { onSelect(option) } }
    }
}
