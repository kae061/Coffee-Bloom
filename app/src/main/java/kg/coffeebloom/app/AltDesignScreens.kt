package kg.coffeebloom.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class AltTab(val title: String, val glyph: AltGlyph) {
    Home("Главная", AltGlyph.Home), Nearby("Рядом", AltGlyph.Place),
    Orders("Заказы", AltGlyph.Orders), Favorites("Клуб", AltGlyph.Heart), Profile("Профиль", AltGlyph.Profile)
}

@Composable
internal fun AltBloomShell(tab: AltTab?, customer: Customer, activeOrder: Order?, onTab: (AltTab) -> Unit,
    onCart: () -> Unit, onOrder: (Order) -> Unit, onSwitch: () -> Unit, content: @Composable () -> Unit) {
    val now by rememberClock(15_000)
    MaterialTheme(colorScheme = AltStyle.colors) {
        Column(Modifier.fillMaxSize().background(AltStyle.Canvas)) {
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp, vertical=4.dp),
                horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) {
                Text("COFFEE\nBLOOM", Modifier.weight(1f).padding(end=8.dp), color=AltStyle.Emerald,
                    fontFamily=DisplayFont, fontSize=20.sp, lineHeight=20.sp)
                DesignModeSwitch(true, onSwitch)
            }
            Box(Modifier.weight(1f)) { content() }
            if(tab != null) {
                AnimatedVisibility(customer.cart.isNotEmpty() || activeOrder != null,
                    enter=slideInVertically(altSpring()) { it } + fadeIn(altSpring()),
                    exit=slideOutVertically(altSpring()) { it } + fadeOut(altSpring())) {
                    val count=customer.cart.sumOf { it.quantity }
                    Row(Modifier.padding(horizontal=16.dp, vertical=8.dp).fillMaxWidth()
                        .altPulse(count to customer.cart.sumOf(CartLine::price))
                        .clip(CircleShape).background(AltStyle.Emerald)
                        .altTap(onClick={ if(count>0) onCart() else activeOrder?.let(onOrder) })
                        .padding(16.dp), verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        AltIcon(AltGlyph.Bag, color=Color.White)
                        Text(if(count>0) "Корзина: $count поз. · ${som(customer.cart.sumOf(CartLine::price))}"
                            else if(activeOrder!=null) "Заказ #${activeOrder.number} · ${if(activeOrder.isReady(now)) "Готов" else "Готовим"}"
                            else "Корзина пуста", Modifier.weight(1f), color=Color.White, fontSize=14.sp)
                        AltIcon(AltGlyph.Arrow, color=Color.White)
                    }
                }
                Row(Modifier.fillMaxWidth().background(Color.White).padding(horizontal=8.dp, vertical=8.dp)) {
                    AltTab.entries.forEach { item ->
                        val scale=animateFloatAsState(if(item==tab) 1.08f else 1f, altSpring(), label="tab")
                        Column(Modifier.weight(1f).clip(AltStyle.Radius).altTap(selected=item==tab, onClick={onTab(item)})
                            .padding(vertical=8.dp), horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.graphicsLayer { scaleX=scale.value; scaleY=scale.value }) {
                                AltIcon(item.glyph, color=if(item==tab) AltStyle.Emerald else AltStyle.Muted,
                                    filled=item==tab && item==AltTab.Favorites)
                            }
                            Text(item.title, color=if(item==tab) AltStyle.Emerald else AltStyle.Muted, fontSize=12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AltTitle(title: String, trailing: String? = null, action: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color=AltStyle.Ink, fontSize=24.sp, fontWeight=FontWeight.Medium)
        if(trailing!=null) TextButton(action) { Text(trailing, color=AltStyle.Muted, fontSize=12.sp) }
    }
}

@Composable
internal fun AltPageHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp, vertical=4.dp), verticalAlignment=Alignment.CenterVertically) {
        AltIconButton(AltGlyph.Back, "Назад", onClick=onBack)
        Text(title, Modifier.weight(1f).padding(end=48.dp), color=AltStyle.Ink, textAlign=TextAlign.Center,
            fontSize=20.sp, fontWeight=FontWeight.Medium)
    }
}

@Composable
internal fun AltHomeScreen(store: BloomStore, customer: Customer, onProduct: (Product) -> Unit,
    onSearch: () -> Unit, onLocation: () -> Unit, onProfile: () -> Unit, onCart: () -> Unit, onPickup: () -> Unit,
    onOrderUsual: () -> Unit) {
    var pickup by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableIntStateOf(0) }
    var promo by rememberSaveable { mutableStateOf(false) }
    val selected=products.filter { when(category) { 1->it.category==Category.Coffee; 2->it.id=="matcha"; 3->it.category==Category.Dessert; else->true } }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement=Arrangement.spacedBy(24.dp), contentPadding=PaddingValues(bottom=24.dp)) {
        item("header") {
            Column(Modifier.fillMaxWidth().background(if(pickup) AltStyle.Sage else AltStyle.Emerald)
                .padding(16.dp), verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.Center) {
                    AltChip("Ежедневный кофе", !pickup) { pickup=false }
                    Spacer(Modifier.width(8.dp))
                    AltChip("Pickup Hero", pickup) { pickup=true; onPickup() }
                }
                AnimatedContent(pickup, transitionSpec={
                    (fadeIn(altSpring()) + slideInVertically(altSpring()) { it/8 }) togetherWith fadeOut(altSpring())
                }, label="home style") { hero ->
                    if(hero) {
                        Column(horizontalAlignment=Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth()) {
                                AltIconButton(AltGlyph.Menu,"Профиль",Modifier.align(Alignment.CenterStart),onClick=onProfile)
                                Text("COFFEE\nBLOOM",Modifier.align(Alignment.Center),color=Color.White,
                                    fontFamily=DisplayFont,fontSize=24.sp,lineHeight=24.sp,textAlign=TextAlign.Center)
                                AltIconButton(AltGlyph.Bag,"Корзина",Modifier.align(Alignment.CenterEnd),onClick=onCart)
                            }
                            Text("NEED A\nPICKUP?",Modifier.padding(top=32.dp,bottom=24.dp),color=Color.White,
                                fontFamily=DisplayFont,fontSize=56.sp,lineHeight=56.sp,textAlign=TextAlign.Center)
                            AltSearchLauncher("Search your drink.", onSearch, true)
                            CoffeeImage("banner_latte.png", Modifier.fillMaxWidth().height(320.dp), Color.Transparent, ContentScale.Fit)
                        }
                    } else {
                        Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                AltIconButton(AltGlyph.Search,"Поиск",color=Color.White,onClick=onSearch)
                                Column(Modifier.weight(1f).clip(CircleShape).altTap(onClick=onLocation).padding(8.dp),
                                    horizontalAlignment=Alignment.CenterHorizontally) {
                                    Text("Кофейня · Бишкек",color=Color.White.copy(alpha=.75f),fontSize=12.sp)
                                    Text(if(customer.table!=null) "Стол №${customer.table}" else "Coffee Bloom · с собой",
                                        color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Medium,textAlign=TextAlign.Center)
                                }
                                Box {
                                    AltIconButton(AltGlyph.Profile,"Профиль",background=AltStyle.Sage,onClick=onProfile)
                                    Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(Color(0xFFC55748),CircleShape))
                                }
                            }
                            Text("Ваш ежедневный\nкофейный ритуал",color=Color.White,fontSize=32.sp,lineHeight=36.sp,
                                fontWeight=FontWeight.Medium)
                            AltSearchLauncher("Найти свой напиток", onSearch)
                        }
                    }
                }
                LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    items(4) { index ->
                        AltEntrance(index) {
                            val names=listOf("Всё","Кофе","Матча и чай","Десерты")
                            val photos=listOf("cappuccino","espresso","matcha","croissant")
                            Row(Modifier.heightIn(min=48.dp).clip(CircleShape)
                                .background(if(category==index) Color.White else Color.White.copy(alpha=.12f))
                                .altTap(selected=category==index,onClick={category=index}).padding(8.dp),
                                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                Photo(photos[index],Modifier.size(32.dp).clip(CircleShape))
                                Text(names[index],Modifier.padding(end=8.dp),fontSize=14.sp,
                                    color=if(category==index) AltStyle.Emerald else if(pickup) AltStyle.Emerald else Color.White)
                            }
                        }
                    }
                }
            }
        }
        store.usualDrink?.let { drink ->
            item("usual-drink", "usual-drink") {
                UsualDrinkCard(drink, onOrderUsual, Modifier.padding(horizontal = 16.dp), alternative = true)
            }
        }
        item("promo") {
            Row(Modifier.padding(horizontal=16.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(AltStyle.Ink).altTap(onClick={promo=true}).padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                CoffeeImage("banner_latte.png",Modifier.size(112.dp,144.dp),Color.Transparent,ContentScale.Fit)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("Discount 50%",color=Color.White,fontSize=28.sp,fontWeight=FontWeight.Medium)
                    Text("Кофейная пауза",color=Color.White.copy(alpha=.8f),fontSize=14.sp)
                    Text("Дизайн-концепт · подробнее →",color=AltStyle.Sage,fontSize=12.sp)
                }
            }
        }
        item("trending-title") { Box(Modifier.padding(horizontal=16.dp)) { AltTitle("Хиты", "Все напитки", onSearch) } }
        item("trending") {
            LazyRow(contentPadding=PaddingValues(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                items(selected.take(5),key={it.id}) { product ->
                    AltEntrance(selected.indexOf(product),product.id) {
                        Column(Modifier.width(168.dp).clip(AltStyle.Radius).background(Color.White)
                            .altTap(onClick={onProduct(product)}).padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Photo(product.id,Modifier.size(128.dp).clip(CircleShape))
                            Text(product.name,color=AltStyle.Ink,fontSize=16.sp,textAlign=TextAlign.Center,minLines=2)
                            AltRating(product)
                            Text(som(product.price),color=AltStyle.Emerald,fontSize=16.sp,fontWeight=FontWeight.Medium)
                            AltIconButton(AltGlyph.Plus,"Собрать ${product.name}",background=AltStyle.Emerald,color=Color.White,onClick={onProduct(product)})
                        }
                    }
                }
            }
        }
        item("collections-title") { Box(Modifier.padding(horizontal=16.dp)) { AltTitle("Для вас") } }
        item("collections") {
            LazyRow(contentPadding=PaddingValues(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                items(listOf("filter_coffee","americano","iced_latte")) { id ->
                    val product=productById.getValue(id)
                    Box(Modifier.width(240.dp).height(200.dp).clip(AltStyle.Radius).altTap(onClick={onProduct(product)})) {
                        Photo(id,Modifier.matchParentSize())
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent,AltStyle.Ink.copy(alpha=.85f)))))
                        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                            Text(product.name,color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Medium)
                            Text("Собрать свой вкус →",color=Color.White,fontSize=14.sp)
                        }
                    }
                }
            }
        }
        item("catalog-title") { Box(Modifier.padding(horizontal=16.dp)) { AltTitle("Your daily brew") } }
        items(selected.chunked(2),key={it.first().id}) { row ->
            Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                row.forEach { product ->
                    AltEntrance(selected.indexOf(product)%6,product.id,Modifier.weight(1f)) {
                        AltProductCard(product,product.id in store.favorites,{store.toggleFavorite(product.id)},{onProduct(product)})
                    }
                }
                if(row.size==1) Spacer(Modifier.weight(1f))
            }
        }
        item { Text("Рейтинги на витрине демонстрационные",Modifier.padding(horizontal=16.dp),color=AltStyle.Muted,fontSize=12.sp) }
    }
    if(promo) AlertDialog(onDismissRequest={promo=false},title={Text("Кофейная пауза")},
        text={Text("Баннер показывает оформление акции из референса. В этой демо-версии действуют цены каталога; скидка 50% не применяется.")},
        confirmButton={TextButton({promo=false}){Text("К напиткам")}})
}

@Composable
internal fun AltSearchLauncher(text: String, onClick: () -> Unit, translucent: Boolean=false) {
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clip(CircleShape)
        .background(if(translucent) Color.White.copy(alpha=.28f) else Color.White)
        .altTap(onClick=onClick).padding(horizontal=24.dp,vertical=16.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(text,Modifier.weight(1f),color=AltStyle.Emerald,fontSize=16.sp)
        AltIcon(AltGlyph.Search)
    }
}

internal fun altRating(product: Product) = when(product.id) { "cappuccino","latte","matcha","cheesecake" -> 4.9; "espresso","brownie" -> 4.7; else -> 4.8 }

@Composable
internal fun AltRating(product: Product) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        AltIcon(AltGlyph.Star,Modifier.size(12.dp),AltStyle.Gold)
        Text("${altRating(product)}",color=AltStyle.Muted,fontSize=12.sp)
    }
}

@Composable
internal fun AltProductCard(product: Product, favorite: Boolean, onFavorite: () -> Unit, onClick: () -> Unit, list: Boolean=false) {
    val card=Modifier.fillMaxWidth().shadow(4.dp,AltStyle.Radius,
        ambientColor=AltStyle.Emerald.copy(alpha=.08f),spotColor=AltStyle.Emerald.copy(alpha=.08f))
        .clip(AltStyle.Radius).background(Color.White).altTap(onClick=onClick)
    if(list) {
        Row(card.padding(8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
            Photo(product.id,Modifier.size(88.dp).clip(RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(product.name,color=AltStyle.Ink,fontSize=16.sp)
                AltRating(product)
                Text(som(product.price),color=AltStyle.Emerald,fontSize=16.sp)
            }
            AltIconButton(AltGlyph.Heart,if(favorite) "Убрать из избранного" else "В избранное",
                Modifier.altPulse(favorite),filled=favorite,onClick=onFavorite)
        }
    } else {
        Column(card.padding(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(AltStyle.Well)) {
                Photo(product.id,Modifier.matchParentSize())
                AltIconButton(AltGlyph.Heart,if(favorite) "Убрать из избранного" else "В избранное",
                    Modifier.align(Alignment.TopStart).altPulse(favorite),filled=favorite,background=Color.White.copy(alpha=.92f),onClick=onFavorite)
                if(product.id in listOf("cappuccino","latte","matcha")) {
                    Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).background(Color.White,CircleShape),contentAlignment=Alignment.Center) {
                        AltIcon(AltGlyph.Fire,Modifier.size(16.dp),AltStyle.Emerald)
                    }
                }
            }
            Text(product.name,Modifier.padding(horizontal=8.dp),color=AltStyle.Ink,fontSize=16.sp,minLines=2)
            Row(Modifier.fillMaxWidth().padding(start=8.dp,end=8.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(som(product.price),Modifier.weight(1f),color=AltStyle.Emerald,fontSize=14.sp,fontWeight=FontWeight.Medium)
                AltRating(product)
            }
        }
    }
}
