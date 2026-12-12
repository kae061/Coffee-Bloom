package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate

@Composable
internal fun AltAction(title: String, subtitle: String, onClick: () -> Unit) {
    val style = LocalBloomStyle.current
    Row(Modifier.fillMaxWidth().clip(style.Radius).background(style.Surface).altTap(onClick=onClick).padding(24.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(title,color=style.Ink,fontSize=20.sp,fontWeight=FontWeight.Medium)
            if(subtitle.isNotBlank()) Text(subtitle,color=style.Muted,fontSize=14.sp)
        }
        AltIcon(AltGlyph.Arrow)
    }
}

@Composable
internal fun AltProfileScreen(customer: Customer, phone: String?, onSignIn: () -> Unit, onEditName: (String) -> Unit,
    onOrders: () -> Unit, onTables: () -> Unit, onCard: () -> Unit, onClub: () -> Unit,
    onLocation: () -> Unit, onInfo: (ProfileSection) -> Unit, onSignOut: () -> Unit, onSwitch: () -> Unit) {
    val style = LocalBloomStyle.current
    var editing by rememberSaveable {mutableStateOf(false)}
    var name by rememberSaveable(customer.name) {mutableStateOf(customer.name)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {AltTitle("Ваш Coffee Bloom")}
        item {
            Column(Modifier.fillMaxWidth().background(style.Hero,style.Radius).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Text(customer.name.ifBlank {if(phone==null) "Кофе начинается с вас" else "Ваш кофейный ритуал"},color=Color.White,fontSize=28.sp)
                Text(phone ?: "Войдите, чтобы заказывать и копить баллы",color=Color.White,fontSize=14.sp)
                if(phone==null) AltChip("Войти",onClick=onSignIn) else AltChip("Изменить имя"){editing=true}
            }
        }
        item {AltAction("Мои заказы","История и текущий заказ",onOrders)}
        item {AltAction("Bloom Club","${customer.points} баллов · ${customer.cups} чашек",onClub)}
        item {AltAction("Кофейня и получение",customer.table?.let {"Стол №$it"} ?: "Бишкек · с собой",onLocation)}
        item {AltAction("Столики","Бронирование и QR стола",onTables)}
        if(phone!=null) item {AltAction("Способ оплаты",if(customer.demoCard)Payment.DemoCard.title else "При получении",onCard)}
        items(ProfileSection.entries) {section->AltAction(section.title,""){onInfo(section)}}
        item {AltAction("Настройки", "Тема, напоминания и обновление меню", onSwitch)}
        if(phone!=null) item {TextButton(onSignOut){Text("Выйти из профиля")}}
    }
    if(editing) AlertDialog(onDismissRequest={editing=false},title={Text("Ваше имя")},
        text={OutlinedTextField(name,{name=it.take(48)},label={Text("Имя")})},
        confirmButton={TextButton({onEditName(name.trim());editing=false}){Text("Сохранить")}},
        dismissButton={TextButton({editing=false}){Text("Отмена")}})
}

@Composable
internal fun AltFavoritesScreen(store: BloomViewModel, customer: Customer, onProduct: (Product) -> Unit,
    onClub: () -> Unit, onMenu: () -> Unit) {
    val style = LocalBloomStyle.current
    val ui by store.state.collectAsStateWithLifecycle()
    val saved=products.filter {it.id in ui.favorites}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {AltTitle("Bloom Club")}
        item {
            AltEntrance {
                Column(Modifier.fillMaxWidth().clip(style.Radius).background(style.Hero)
                    .altTap(onClick=onClub).padding(24.dp), verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    Text("Каждая чашка — маленькая радость",color=Color.White,fontSize=24.sp,lineHeight=28.sp)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(24.dp)) {
                        Column(Modifier.weight(1f)) {
                            AnimatedContent(customer.points,label="club points") { points ->
                                Text("$points",color=Color.White,fontSize=32.sp,fontWeight=FontWeight.Medium)
                            }
                            Text("баллов",color=Color.White.copy(alpha=.8f),fontSize=14.sp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("${customer.cups}",color=Color.White,fontSize=32.sp,fontWeight=FontWeight.Medium)
                            Text("чашек на счёте",color=Color.White.copy(alpha=.8f),fontSize=14.sp)
                        }
                    }
                    Text("Бонусы, подарки и абонемент →",color=Color.White,fontSize=14.sp)
                }
            }
        }
        item {AltTitle("Любимые вкусы")}
        if(saved.isEmpty()) item {
            Text("Сохраните напиток сердечком — он будет ждать здесь",color=style.Muted,fontSize=16.sp)
            Spacer(Modifier.height(24.dp))
            AltButton("Выбрать любимый кофе",onClick=onMenu)
        }
        items(saved.chunked(2),key={it.first().id}) {row->
            Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                row.forEach {product->Box(Modifier.weight(1f)) {AltProductCard(product,true,{store.toggleFavorite(product.id)},{onProduct(product)})}}
                if(row.size==1)Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun AltOrdersScreen(customer: Customer, signedIn: Boolean, onOrder: (Order) -> Unit, onMenu: () -> Unit, onSignIn: () -> Unit) {
    val style = LocalBloomStyle.current
    val now by rememberClock(15_000)
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {AltTitle("Ваши заказы")}
        if(!signedIn) item {AltAction("Войти в профиль","История заказов сохранится на устройстве",onSignIn)}
        if(customer.orders.isEmpty()) item {
            AltEmptyState("Время для первой чашки", "Любимый вкус, удобное время — дальше позаботимся мы.", "Открыть меню", onMenu)
        }
        items(customer.orders,key={it.id}) {order->
            AltEntrance(customer.orders.indexOf(order)%6,order.id) {
                Column(Modifier.fillMaxWidth().clip(style.Radius).background(style.Surface)
                    .altTap(onClick={onOrder(order)}).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text("#${order.number}",color=style.Emerald,fontSize=24.sp)
                        Text(som(order.total),color=style.Ink,fontSize=20.sp)
                    }
                    Text(when {order.completed->"Получен";order.isReady(now)->"Готов к получению";else->"Готовим · к ${shopTime(order.readyAt)}"},color=style.Muted)
                    LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        items(order.lines) {line->Photo(line.productId,Modifier.size(64.dp).clip(CircleShape))}
                    }
                    Text(order.lines.joinToString {"${it.product.name} × ${it.quantity}"},color=style.Ink,fontSize=14.sp)
                    Text("Детали, QR и повтор заказа →",color=style.Emerald,fontSize=14.sp)
                }
            }
        }
    }
}

@Composable
internal fun AltCartScreen(customer: Customer, comment: String, onComment: (String) -> Unit, onBack: () -> Unit,
    onMenu: () -> Unit, onLocation: () -> Unit, onClear: () -> Unit, onAdjust: (String,Int) -> Unit, onCheckout: () -> Unit) {
    val style = LocalBloomStyle.current
    Column(Modifier.fillMaxSize().imePadding()) {
        AltPageHeader("Ваша корзина",onBack)
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            if(customer.cart.isEmpty()) item {
                AltEmptyState("Ваша кофейная пауза", "Добавьте любимый напиток. Мы сохраним все ваши пожелания.", "Найти свой кофе", onMenu)
            }
            items(customer.cart,key={it.key}) {line->
                Column(Modifier.fillMaxWidth().background(style.Surface,style.Radius).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        Photo(line.productId,Modifier.size(88.dp).clip(style.Radius))
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Text(line.product.name,color=style.Ink,fontSize=20.sp)
                            Text(line.summary,color=style.Muted,fontSize=14.sp)
                            AnimatedContent(line.price,label="line price") { price ->
                                Text(som(price),color=style.Emerald,fontSize=16.sp,fontWeight=FontWeight.Medium)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        TextButton({onAdjust(line.key,-line.quantity)}){Text("Удалить")}
                        Spacer(Modifier.weight(1f))
                        TextButton({onAdjust(line.key,-1)},Modifier.semantics {contentDescription="Уменьшить количество ${line.product.name}"}){Text("−",fontSize=24.sp)}
                        AnimatedContent(line.quantity,Modifier.semantics {liveRegion=LiveRegionMode.Polite},label="quantity") { quantity ->
                            Text("$quantity",color=style.Ink)
                        }
                        IconButton({if(line.quantity<99)onAdjust(line.key,1)},
                            Modifier.semantics {contentDescription="Увеличить количество ${line.product.name}"},
                            enabled=line.quantity<99){AltIcon(AltGlyph.Plus)}
                    }
                }
            }
            if(customer.cart.isNotEmpty()) {
                item {AltAction("Получение",customer.table?.let {"К столу №$it"} ?: "С собой",onLocation)}
                item {OutlinedTextField(comment,{onComment(it.take(300))},Modifier.fillMaxWidth(),label={Text("Комментарий к заказу")},shape=style.Radius)}
                item {TextButton(onClear){Text("Очистить корзину")}}
            }
        }
        if(customer.cart.isNotEmpty()) Surface(color=style.Surface,shadowElevation=8.dp) {
            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("Итого",color=style.Muted,fontSize=16.sp)
                    AnimatedContent(customer.cart.sumOf(CartLine::price),label="cart price") { total ->
                        Text(som(total),color=style.Ink,fontSize=24.sp,fontWeight=FontWeight.Medium)
                    }
                }
                AltButton("К оформлению",onClick=onCheckout)
            }
        }
    }
}

@Composable
internal fun AltCheckoutScreen(customer: Customer, onBack: () -> Unit, onLink: () -> Unit, onLocation: () -> Unit,
    onPlace: (Long?,Payment,Boolean,Boolean) -> Unit) {
    val style = LocalBloomStyle.current
    var pickup by rememberSaveable {mutableStateOf<Long?>(null)}
    var day by rememberSaveable {mutableStateOf("")}
    var payment by rememberSaveable {mutableStateOf(Payment.AtCafe)}
    var cup by rememberSaveable {mutableStateOf(false)}
    var points by rememberSaveable {mutableStateOf(false)}
    var error by rememberSaveable {mutableStateOf<String?>(null)}
    val now by rememberClock(15_000)
    val today=Instant.ofEpochMilli(now).atZone(shopZone).toLocalDate()
    val selectedDay=if(day.isBlank())today else maxOf(today,LocalDate.parse(day))
    val slots=remember(selectedDay,now){serviceSlots(selectedDay,now,5,5,5)}
    LaunchedEffect(slots){if(pickup !in slots)pickup=null}
    val selectedPayment=if(customer.demoCard)payment else Payment.AtCafe
    val quote=customer.quote(cup,points)
    Column(Modifier.fillMaxSize()) {
        AltPageHeader("Почти готово",onBack)
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
            item {AltAction("Получение",customer.table?.let {"К столу №$it"} ?: "С собой · Бишкек",onLocation)}
            if(customer.table==null) item {
                Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    AltTitle("Когда заберёте?")
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        AltChip("Сегодня",selectedDay==today){day=today.toString();pickup=null}
                        AltChip("Завтра",selectedDay!=today){day=today.plusDays(1).toString();pickup=null}
                    }
                    if(slots.isEmpty()) Text("На сегодня время закончилось. Выберите завтра.",color=style.Muted)
                    LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        items(slots){time->AltChip(shopTime(time),pickup==time){pickup=time;error=null}}
                    }
                }
            }
            item {
                AltTitle("Оплата")
                LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    item {AltChip("При получении",selectedPayment==Payment.AtCafe){payment=Payment.AtCafe}}
                    if(customer.demoCard)item {AltChip("Демо-карта",selectedPayment==Payment.DemoCard){payment=Payment.DemoCard}}
                }
                TextButton(onLink){Text(if(customer.demoCard) "Управлять демо-картой" else "Добавить демо-карту")}
            }
            item {
                AltTitle("Бонусы")
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Использовать чашку (${customer.cups})",Modifier.weight(1f),color=style.Ink)
                    Switch(cup,{cup=it},enabled=customer.cups>0 && customer.cart.any {it.product.category==Category.Coffee})
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Списать баллы (${customer.points})",Modifier.weight(1f),color=style.Ink)
                    Switch(points,{points=it},enabled=customer.points>0)
                }
                if(quote.cupDiscount>0)Text("Чашка: −${som(quote.cupDiscount)}",color=style.Muted)
                if(quote.points>0)Text("Баллы: −${quote.points}",color=style.Muted)
                Text("Будет начислено ${quote.earned} баллов",color=style.Muted)
            }
            item {Text("Демонстрационный заказ. Деньги не списываются.",color=style.Muted,fontSize=14.sp)}
        }
        Column(Modifier.fillMaxWidth().background(style.Surface).padding(16.dp).animateContentSize(),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if(error!=null) Text(error.orEmpty(),Modifier.semantics {liveRegion=LiveRegionMode.Polite},
                color=MaterialTheme.colorScheme.error,fontSize=14.sp)
            AltButton("Заказать · ${som(quote.total)}") {
                if(customer.cart.isEmpty())error="Корзина пуста"
                else if(customer.table==null && (pickup==null || pickup!!<System.currentTimeMillis()+4*60_000L))error="Выберите доступное время получения"
                else onPlace(pickup,selectedPayment,cup,points)
            }
        }
    }
}

@Composable
private fun AltEmptyState(title: String, description: String, action: String, onAction: () -> Unit) {
    val style = LocalBloomStyle.current
    Column(Modifier.fillMaxWidth().clip(style.Radius).background(style.Cream).padding(24.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Photo("cappuccino", Modifier.fillMaxWidth().height(176.dp).clip(style.Radius))
        Text(title,color=style.Ink,fontSize=28.sp,lineHeight=32.sp,fontWeight=FontWeight.Medium)
        Text(description,color=style.Muted,fontSize=16.sp,lineHeight=24.sp)
        AltButton(action,onClick=onAction)
    }
}
