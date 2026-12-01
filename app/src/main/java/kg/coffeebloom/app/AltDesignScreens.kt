package kg.coffeebloom.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class AltTab(val title: String, val glyph: AltGlyph) {
    Home("Меню", AltGlyph.Home), Nearby("Рядом", AltGlyph.Place),
    Orders("Заказы", AltGlyph.Orders), Favorites("Клуб", AltGlyph.Heart), Profile("Профиль", AltGlyph.Profile)
}

@Composable
internal fun AltBloomShell(tab: AltTab?, customer: Customer, activeOrder: Order?, onTab: (AltTab) -> Unit,
    onCart: () -> Unit, onOrder: (Order) -> Unit, content: @Composable () -> Unit) {
    val now by rememberClock(15_000)
    MaterialTheme(colorScheme = AltStyle.colors) {
        Column(Modifier.fillMaxSize().background(AltStyle.Canvas)) {
            Box(Modifier.weight(1f)) { content() }
            if (tab != null) {
                AnimatedVisibility(customer.cart.isNotEmpty() || activeOrder != null,
                    enter = slideInVertically(altSpring()) { it / 2 } + fadeIn(),
                    exit = slideOutVertically(altSpring()) { it / 2 } + fadeOut()) {
                    val count = customer.cart.sumOf { it.quantity }
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                        .altPulse(count to customer.cart.sumOf(CartLine::price))
                        .clip(RoundedCornerShape(20.dp)).background(AltStyle.Emerald)
                        .altTap(onClick = { if (count > 0) onCart() else activeOrder?.let(onOrder) })
                        .padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AltIcon(if (count > 0) AltGlyph.Bag else AltGlyph.Orders, color = Color.White)
                        Column(Modifier.weight(1f)) {
                            Text(if (count > 0) "Корзина · $count поз." else "Заказ #${activeOrder?.number}",
                                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(if (count > 0) "Всё готово к оформлению" else
                                if (activeOrder?.isReady(now) == true) "Готов к получению" else "Бариста готовит ваш заказ",
                                color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
                        }
                        if (count > 0) AnimatedContent(customer.cart.sumOf(CartLine::price), label = "cart total") { total ->
                            Text(som(total), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        }
                        AltIcon(AltGlyph.Arrow, color = Color.White)
                    }
                }
                HorizontalDivider(color = AltStyle.Hairline)
                NavigationBar(containerColor = AltStyle.Surface, tonalElevation = 0.dp,
                    windowInsets = WindowInsets(0, 0, 0, 0)) {
                    AltTab.entries.forEach { item ->
                        val scale by animateFloatAsState(if (item == tab) 1f else .94f, altSpring(), label = "navigation icon")
                        NavigationBarItem(selected = item == tab, onClick = { if (item != tab) onTab(item) },
                            icon = {
                                Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) {
                                    AltIcon(item.glyph, color = if (item == tab) AltStyle.Emerald else AltStyle.Muted,
                                        filled = item == tab && item == AltTab.Favorites)
                                }
                            },
                            label = { Text(item.title, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = AltStyle.Emerald,
                                selectedTextColor = AltStyle.Emerald, unselectedTextColor = AltStyle.Muted,
                                indicatorColor = AltStyle.Well))
                    }
                }
            }
        }
    }
}

@Composable
internal fun AltTitle(title: String, trailing: String? = null, action: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, color = AltStyle.Ink,
            fontSize = 24.sp, fontWeight = FontWeight.Medium)
        if (trailing != null) TextButton(action) { Text(trailing, color = AltStyle.Emerald, fontSize = 14.sp) }
    }
}

@Composable
internal fun AltPageHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        AltIconButton(AltGlyph.Back, "Назад", onClick = onBack)
        Text(title, Modifier.weight(1f).padding(end = 48.dp).semantics { heading() }, color = AltStyle.Ink,
            textAlign = TextAlign.Center, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AltHomeScreen(store: BloomStore, customer: Customer, onProduct: (Product) -> Unit,
    onSearch: () -> Unit, onLocation: () -> Unit, onProfile: () -> Unit, onCart: () -> Unit, onPickup: () -> Unit,
    onOrderUsual: () -> Unit) {
    var category by rememberSaveable { mutableStateOf(Category.All) }
    val selected = remember(category) { products.filter { category == Category.All || it.category == category } }
    val featured = productById.getValue("cappuccino")
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item("header") {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("coffee bloom.", color = AltStyle.Emerald, fontFamily = DisplayFont, fontSize = 28.sp)
                        Text("Ваша маленькая пауза", color = AltStyle.Muted, fontSize = 14.sp)
                    }
                    Box {
                        AltIconButton(AltGlyph.Bag, "Открыть корзину", background = AltStyle.Surface, onClick = onCart)
                        if (customer.cart.isNotEmpty()) Badge(Modifier.align(Alignment.TopEnd),
                            containerColor = AltStyle.Emerald, contentColor = Color.White) {
                            Text(customer.cart.sumOf { it.quantity }.toString())
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    AltIconButton(AltGlyph.Profile, "Профиль", background = AltStyle.Well, onClick = onProfile)
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AltStyle.Surface)
                    .altTap(onClick = onLocation).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AltIcon(AltGlyph.Place)
                    Column(Modifier.weight(1f)) {
                        Text("Бишкек · Coffee Bloom", color = AltStyle.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(customer.table?.let { "К столу №$it · изменить" } ?: "С собой · изменить получение",
                            color = AltStyle.Muted, fontSize = 12.sp)
                    }
                    AltIcon(AltGlyph.Arrow)
                }
            }
        }
        item("hero") {
            AltEntrance {
                Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(AltStyle.Emerald).padding(24.dp)) {
                    Text("ПОРА СДЕЛАТЬ ПАУЗУ", color = AltStyle.Sage, fontSize = 12.sp, letterSpacing = 1.sp)
                    Text("Хороший день.\nХороший кофе.", Modifier.padding(top = 12.dp), color = Color.White,
                        fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Знакомый вкус.\nИменно как вы любите.", color = Color.White.copy(alpha = .85f),
                                fontSize = 14.sp, lineHeight = 21.sp)
                            TextButton(onClick = { onProduct(featured) },
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                                contentPadding = PaddingValues(0.dp)) {
                                Text("Мой капучино", fontSize = 14.sp)
                                Spacer(Modifier.width(8.dp))
                                AltIcon(AltGlyph.Arrow, color = Color.White)
                            }
                        }
                        BloomCup(featured, DrinkOptions(), Modifier.weight(1f).height(192.dp), dark = true)
                    }
                }
            }
        }
        store.usualDrink?.let { drink ->
            item("usual-drink") {
                AltEntrance(1) {
                    UsualDrinkCard(drink, onOrderUsual, Modifier.padding(horizontal = 20.dp), alternative = true)
                }
            }
        }
        item("search") {
            Box(Modifier.padding(horizontal = 20.dp)) { AltSearchLauncher("Кофе, матча или что-то сладкое?", onSearch) }
        }
        stickyHeader("categories") {
            LazyRow(Modifier.fillMaxWidth().background(AltStyle.Canvas).padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Category.entries, key = { it.name }) { item ->
                    AltChip(item.title, category == item) { category = item }
                }
            }
        }
        item("catalog-title") {
            Box(Modifier.padding(horizontal = 20.dp)) {
                AltTitle(if (category == Category.All) "Что вам приготовить?" else category.title)
            }
        }
        items(selected.chunked(2), key = { "catalog-${it.first().id}" }) { row ->
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { product ->
                    AltEntrance(selected.indexOf(product) % 4, category to product.id, Modifier.weight(1f)) {
                        AltProductCard(product, product.id in store.favorites,
                            { store.toggleFavorite(product.id) }, { onProduct(product) })
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item("footer") {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("С заботой о вашей паузе.", color = AltStyle.Emerald, fontSize = 16.sp)
                Text("Coffee Bloom · Бишкек", color = AltStyle.Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun AltSearchLauncher(text: String, onClick: () -> Unit, translucent: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(20.dp))
        .background(if (translucent) AltStyle.Well else AltStyle.Surface)
        .altTap(label = "Открыть поиск", onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AltIcon(AltGlyph.Search, color = AltStyle.Muted)
        Text(text, Modifier.weight(1f), color = AltStyle.Muted, fontSize = 14.sp)
    }
}

@Composable
internal fun AltProductCard(product: Product, favorite: Boolean, onFavorite: () -> Unit,
    onClick: () -> Unit, list: Boolean = false) {
    val card = Modifier.fillMaxWidth().clip(AltStyle.Radius).background(AltStyle.Surface)
        .altTap(label = "Выбрать ${product.name}", onClick = onClick)
    if (list) {
        Row(card.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Photo(product.id, Modifier.size(80.dp).clip(RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(product.name, color = AltStyle.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(if (product.isDrink) "${product.volume} мл" else "Одна порция", color = AltStyle.Muted, fontSize = 12.sp)
                Text(som(product.price), color = AltStyle.Emerald, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            AltIconButton(AltGlyph.Heart, if (favorite) "Убрать из избранного" else "В избранное",
                Modifier.altPulse(favorite), filled = favorite, onClick = onFavorite)
        }
    } else {
        Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.padding(8.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                .background(AltStyle.Well)) {
                Photo(product.id, Modifier.matchParentSize())
                AltIconButton(AltGlyph.Heart, if (favorite) "Убрать из избранного" else "В избранное",
                    Modifier.align(Alignment.TopEnd).altPulse(favorite), filled = favorite,
                    background = AltStyle.Surface.copy(alpha = .96f), onClick = onFavorite)
            }
            Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(product.name, color = AltStyle.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, minLines = 2)
                Text(if (product.isDrink) "${product.volume} мл" else "Одна порция", color = AltStyle.Muted, fontSize = 12.sp)
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(som(product.price), Modifier.weight(1f), color = AltStyle.Emerald,
                    fontSize = 16.sp, fontWeight = FontWeight.Medium)
                AltIconButton(AltGlyph.Plus, "Настроить ${product.name}", background = AltStyle.Well, onClick = onClick)
            }
        }
    }
}
