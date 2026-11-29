package kg.coffeebloom.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun AltSearchScreen(store: BloomStore, customer: Customer, onBack: () -> Unit,
    onProduct: (Product) -> Unit, onMap: () -> Unit, onPickup: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var hot by rememberSaveable { mutableStateOf(false) }
    var rating by rememberSaveable { mutableStateOf(false) }
    var pickup by rememberSaveable { mutableStateOf(false) }
    var grid by rememberSaveable { mutableStateOf(true) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var preferences by rememberSaveable(stateSaver = MenuPreferences.saver) { mutableStateOf(MenuPreferences()) }
    val keyboard = LocalSoftwareKeyboardController.current
    val results=remember(query,hot,rating,sort,preferences) {
        val matching=products.filter {
            (query.isBlank() || "${it.name} ${it.description} ${it.category.title}".contains(query.trim(),true)) &&
                (!hot || it.category==Category.Coffee) && (!rating || altRating(it)>=4.8) && preferences.matches(it)
        }
        when(sort) { 1->matching.sortedBy { it.price }; 2->matching.sortedByDescending { it.price }; 3->matching.sortedByDescending(::altRating); else->matching }
    }
    fun clearFilters() {
        hot = false
        rating = false
        pickup = false
        preferences = MenuPreferences()
    }
    fun open(product: Product) { store.rememberSearch(query); onProduct(product) }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {
            AltPageHeader("Найти свой кофе",onBack)
            OutlinedTextField(query,{query=it.take(80)},Modifier.fillMaxWidth(),singleLine=true,
                label={Text("Напиток или десерт")},shape=CircleShape,
                leadingIcon={AltIcon(AltGlyph.Search)},
                trailingIcon={
                    AltIconButton(
                        AltGlyph.Filter,
                        if (preferences.count > 0) "Фильтры · ${preferences.count}" else "Фильтры",
                        background = if (filters || preferences.count > 0) AltStyle.Well else AltStyle.Canvas,
                        onClick = { filters = !filters; keyboard?.hide() }
                    )
                },
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                keyboardActions=KeyboardActions(onSearch={store.rememberSearch(query)}))
        }
        item {
            AltTitle("История", "Очистить", store::clearSearchHistory)
            if(store.searchHistory.isEmpty()) Text("Здесь появятся ваши запросы",color=AltStyle.Muted,fontSize=14.sp)
            else LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(store.searchHistory) { term -> AltChip(term) {query=term} }
            }
        }
        item {
            LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                item { AltChip("Рядом") {onMap()} }
                item { AltChip("Рейтинг 4.8+",rating) {rating=!rating} }
                item { AltChip("С собой",pickup) {pickup=!pickup;if(pickup)onPickup()} }
                item { AltChip("Горячее",hot) {hot=!hot} }
            }
            if(filters) {
                AltEntrance {
                    Column(Modifier.padding(top=16.dp).background(AltStyle.Well,AltStyle.Radius).padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("Фильтры меню",color=AltStyle.Ink,fontSize=20.sp)
                        MenuPreferenceFields(preferences) { preferences = it }
                        Text("Рядом открывает карту кофеен. «С собой» выбирает самовывоз в заказе. Рейтинг — демонстрационные данные витрины.",
                            color=AltStyle.Muted,fontSize=14.sp)
                        if (preferences.count > 0 || hot || rating || pickup) {
                            AltChip("Сбросить фильтры", onClick = ::clearFilters)
                        }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("${results.size} результатов",Modifier.weight(1f),color=AltStyle.Ink,fontSize=16.sp)
                TextButton({sort=(sort+1)%4}) {
                    Text(listOf("По умолчанию","Сначала дешевле","Сначала дороже","По рейтингу")[sort],fontSize=12.sp)
                }
                AltIconButton(if(grid) AltGlyph.Grid else AltGlyph.Orders,
                    if(grid) "Показать списком" else "Показать сеткой",onClick={grid=!grid})
            }
        }
        if(results.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical=32.dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Text("Такого вкуса пока нет",color=AltStyle.Ink,fontSize=24.sp)
                Text("Попробуйте «латте» или уберите фильтры",color=AltStyle.Muted,fontSize=14.sp)
                AltButton("Показать всё") { query = ""; clearFilters(); sort = 0 }
            }
        }
        if(grid) items(results.chunked(2),key={"grid-${it.first().id}"}) { row ->
            Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                row.forEach { product ->
                    AltEntrance(results.indexOf(product)%6,query to product.id,Modifier.weight(1f)) {
                        AltProductCard(product,product.id in store.favorites,{store.toggleFavorite(product.id)},{open(product)})
                    }
                }
                if(row.size==1) Spacer(Modifier.weight(1f))
            }
        } else items(results,key={"list-${it.id}"}) { product ->
            AltEntrance(results.indexOf(product)%6,query to product.id) {
                AltProductCard(product,product.id in store.favorites,{store.toggleFavorite(product.id)},{open(product)},true)
            }
        }
        item { AltTitle("Suggestions · Попробуйте") }
        item {
            LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(listOf("Капучино","Матча","Круассан")) { name -> AltChip(name) {query=name} }
            }
        }
        item { AltTitle("Bought before · Ранее") }
        val previous=customer.orders.flatMap {it.lines}.distinctBy {it.productId}.take(4)
        if(previous.isEmpty()) item { Text("После первого заказа здесь появятся ваши напитки",color=AltStyle.Muted,fontSize=14.sp) }
        else items(previous,key={"previous-${it.productId}"}) { line ->
            AltProductCard(line.product,line.productId in store.favorites,{store.toggleFavorite(line.productId)},{open(line.product)},true)
        }
    }
}
