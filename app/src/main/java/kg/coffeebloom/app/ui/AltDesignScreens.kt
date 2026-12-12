package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import androidx.lifecycle.compose.collectAsStateWithLifecycle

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
    Home("Главная", AltGlyph.Home), Nearby("Рядом", AltGlyph.Place),
    Orders("Заказы", AltGlyph.Orders), Favorites("Избранное", AltGlyph.Heart), Profile("Профиль", AltGlyph.Profile)
}

@Composable
internal fun AltBloomShell(tab: AltTab?, customer: Customer, activeOrder: Order?, onTab: (AltTab) -> Unit,
    onCart: () -> Unit, onOrder: (Order) -> Unit, content: @Composable () -> Unit) {
    val style = LocalBloomStyle.current
    val now by rememberClock(15_000)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Box(Modifier.weight(1f)) { content() }
            if (tab != null) {
                AnimatedVisibility(customer.cart.isNotEmpty() || activeOrder != null,
                    enter = slideInVertically(altSpring()) { it / 2 } + fadeIn(),
                    exit = slideOutVertically(altSpring()) { it / 2 } + fadeOut()) {
                    val count = customer.cart.sumOf { it.quantity }
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                        .altPulse(count to customer.cart.sumOf(CartLine::price))
                        .clip(RoundedCornerShape(20.dp)).background(style.Emerald)
                        .altTap(onClick = { if (count > 0) onCart() else activeOrder?.let(onOrder) })
                        .padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AltIcon(if (count > 0) AltGlyph.Bag else AltGlyph.Orders, color = style.OnEmerald)
                        Column(Modifier.weight(1f)) {
                            Text(if (count > 0) "Корзина · $count поз." else "Заказ #${activeOrder?.number}",
                                color = style.OnEmerald, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(if (count > 0) "Всё готово к оформлению" else
                                if (activeOrder?.isReady(now) == true) "Готов к получению" else "Бариста готовит ваш заказ",
                                color = style.OnEmerald.copy(alpha = .8f), fontSize = 12.sp)
                        }
                        if (count > 0) AnimatedContent(customer.cart.sumOf(CartLine::price), label = "cart total") { total ->
                            Text(som(total), color = style.OnEmerald, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        }
                        AltIcon(AltGlyph.Arrow, color = style.OnEmerald)
                    }
                }
                HorizontalDivider(color = style.Hairline)
                NavigationBar(containerColor = style.Surface, tonalElevation = 0.dp,
                    windowInsets = WindowInsets(0, 0, 0, 0)) {
                    AltTab.entries.forEach { item ->
                        val scale by animateFloatAsState(if (item == tab) 1f else .94f, altSpring(), label = "navigation icon")
                        NavigationBarItem(selected = item == tab, onClick = { if (item != tab) onTab(item) },
                            icon = {
                                Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) {
                                    AltIcon(item.glyph, color = if (item == tab) style.Emerald else style.Muted,
                                        filled = item == tab && item == AltTab.Favorites)
                                }
                            },
                            label = { Text(item.title, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = style.Emerald,
                                selectedTextColor = style.Emerald, unselectedTextColor = style.Muted,
                                indicatorColor = style.Well))
                    }
                }
            }
    }
}

@Composable
internal fun AltTitle(title: String, trailing: String? = null, action: () -> Unit = {}) {
    val style = LocalBloomStyle.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, color = style.Ink,
            fontSize = 24.sp, fontWeight = FontWeight.Medium)
        if (trailing != null) TextButton(action) { Text(trailing, color = style.Emerald, fontSize = 14.sp) }
    }
}

@Composable
internal fun AltPageHeader(title: String, onBack: () -> Unit) {
    val style = LocalBloomStyle.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        AltIconButton(AltGlyph.Back, "Назад", onClick = onBack)
        Text(title, Modifier.weight(1f).padding(end = 48.dp).semantics { heading() }, color = style.Ink,
            textAlign = TextAlign.Center, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AltHomeScreen(store: BloomViewModel, customer: Customer, onProduct: (Product) -> Unit,
    onSearch: () -> Unit, onLocation: () -> Unit, onProfile: () -> Unit, onCart: () -> Unit, onPickup: () -> Unit,
    onOrderUsual: () -> Unit) {
    val ui by store.state.collectAsStateWithLifecycle()
    val style = LocalBloomStyle.current
    var category by rememberSaveable { mutableStateOf(Category.All) }
    val catalog = products
    val columns = LocalBloomWide.current
    val selected = remember(category,catalog) { catalog.filter { it.available && (category == Category.All || it.category == category) } }
    val featured = productById["cappuccino"]?.takeIf(Product::available) ?: products.first { it.available }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item("header") {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("coffee bloom.", color = style.Emerald, fontFamily = DisplayFont, fontSize = 28.sp)
                        Text("Ваша маленькая пауза", color = style.Muted, fontSize = 14.sp)
                    }
                    Box {
                        AltIconButton(AltGlyph.Bag, "Открыть корзину", background = style.Surface, onClick = onCart)
                        if (customer.cart.isNotEmpty()) Badge(Modifier.align(Alignment.TopEnd),
                            containerColor = style.Emerald, contentColor = style.OnEmerald) {
                            Text(customer.cart.sumOf { it.quantity }.toString())
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    AltIconButton(AltGlyph.Profile, "Профиль", background = style.Well, onClick = onProfile)
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(style.Surface)
                    .altTap(onClick = onLocation).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AltIcon(AltGlyph.Place)
                    Column(Modifier.weight(1f)) {
                        Text("Бишкек · Coffee Bloom", color = style.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(customer.table?.let { "К столу №$it · изменить" } ?: "С собой · изменить получение",
                            color = style.Muted, fontSize = 12.sp)
                    }
                    AltIcon(AltGlyph.Arrow)
                }
            }
        }
        item("hero") {
            AltEntrance {
                Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(style.Hero).padding(24.dp)) {
                    Text("ПОРА СДЕЛАТЬ ПАУЗУ", color = style.Sage, fontSize = 12.sp, letterSpacing = 1.sp)
                    Text("Хороший день.\nХороший кофе.", Modifier.padding(top = 12.dp), color = Color.White,
                        fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Знакомый вкус.\nИменно как вы любите.", color = Color.White.copy(alpha = .85f),
                                fontSize = 14.sp, lineHeight = 21.sp)
                            TextButton(onClick = { onProduct(featured) },
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                                contentPadding = PaddingValues(0.dp)) {
                                Text(featured.name, fontSize = 14.sp)
                                Spacer(Modifier.width(8.dp))
                                AltIcon(AltGlyph.Arrow, color = Color.White)
                            }
                        }
                        Photo(featured.id, Modifier.weight(1f).height(192.dp).clip(style.Radius))
                    }
                }
            }
        }
        ui.usualDrink?.let { drink ->
            item("usual-drink") {
                AltEntrance(1) {
                    UsualDrinkCard(drink, onOrderUsual, Modifier.padding(horizontal = 20.dp), alternative = true)
                }
            }
        }
        item("search") {
            Box(Modifier.padding(horizontal = 20.dp)) { AltSearchLauncher("Кофе, матча или что-то сладкое?", onSearch) }
        }
        item("sync") {
            Column(Modifier.padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("Меню доступно офлайн",Modifier.weight(1f),color=style.Muted,fontSize=12.sp)
                    TextButton(store::syncMenu,enabled=!ui.syncing) {Text(if(ui.syncing) "Обновляем…" else "Обновить")}
                }
                ui.syncMessage?.let {Text(it,color=style.Muted,fontSize=12.sp)}
                if (ui.syncFailed) TextButton(store::syncMenu) { Text("Повторить") }
                ui.saveError?.let {Text(it,color=MaterialTheme.colorScheme.error,fontSize=12.sp)}
            }
        }
        stickyHeader("categories") {
            LazyRow(Modifier.fillMaxWidth().background(style.Canvas).padding(vertical = 8.dp),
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
        if(selected.isEmpty()) item("empty-menu") {
            Text("В этой категории пока нет доступных позиций. Выберите другую категорию или обновите меню.",
                Modifier.padding(horizontal=20.dp),color=style.Muted,fontSize=16.sp)
        }
        items(selected.chunked(columns), key = { "catalog-${it.first().id}" }) { row ->
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { product ->
                    AltEntrance(selected.indexOf(product) % 4, category to product.id, Modifier.weight(1f)) {
                        AltProductCard(product, product.id in ui.favorites,
                            { store.toggleFavorite(product.id) }, { onProduct(product) })
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        item("footer") {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("С заботой о вашей паузе.", color = style.Emerald, fontSize = 16.sp)
                Text("Coffee Bloom · Бишкек", color = style.Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun AltSearchLauncher(text: String, onClick: () -> Unit, translucent: Boolean = false) {
    val style = LocalBloomStyle.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(20.dp))
        .background(if (translucent) style.Well else style.Surface)
        .altTap(label = "Открыть поиск", onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AltIcon(AltGlyph.Search, color = style.Muted)
        Text(text, Modifier.weight(1f), color = style.Muted, fontSize = 14.sp)
    }
}

@Composable
internal fun AltProductCard(product: Product, favorite: Boolean, onFavorite: () -> Unit,
    onClick: () -> Unit, list: Boolean = false) {
    val style = LocalBloomStyle.current
    val card = Modifier.fillMaxWidth().clip(style.Radius).background(style.Surface)
        .altTap(label = "Выбрать ${product.name}", onClick = onClick)
    if (list) {
        Row(card.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Photo(product.id, Modifier.size(80.dp).clip(RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(product.name, color = style.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(if (product.isDrink) "${product.volume} мл" else "Одна порция", color = style.Muted, fontSize = 12.sp)
                Text(som(product.price), color = style.Emerald, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            AltIconButton(AltGlyph.Heart, if (favorite) "Убрать из избранного" else "В избранное",
                Modifier.altPulse(favorite), filled = favorite, onClick = onFavorite)
        }
    } else {
        Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.padding(8.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                .background(style.Well)) {
                Photo(product.id, Modifier.matchParentSize())
                AltIconButton(AltGlyph.Heart, if (favorite) "Убрать из избранного" else "В избранное",
                    Modifier.align(Alignment.TopEnd).altPulse(favorite), filled = favorite,
                    background = style.Surface.copy(alpha = .96f), onClick = onFavorite)
            }
            Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(product.name, color = style.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, minLines = 2)
                Text(if (product.isDrink) "${product.volume} мл" else "Одна порция", color = style.Muted, fontSize = 12.sp)
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(som(product.price), Modifier.weight(1f), color = style.Emerald,
                    fontSize = 16.sp, fontWeight = FontWeight.Medium)
                AltIconButton(AltGlyph.Plus, "Настроить ${product.name}", background = style.Well, onClick = onClick)
            }
        }
    }
}
