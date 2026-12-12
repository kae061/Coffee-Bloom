package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import androidx.lifecycle.compose.collectAsStateWithLifecycle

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
internal fun AltSearchScreen(store: BloomViewModel, customer: Customer, onBack: () -> Unit,
    onProduct: (Product) -> Unit, onMap: () -> Unit, onPickup: () -> Unit) {
    val ui by store.state.collectAsStateWithLifecycle()
    val style = LocalBloomStyle.current
    var query by rememberSaveable { mutableStateOf("") }
    val (appliedQuery, serverMatches) = rememberCatalogSearch(store, query)
    var hot by rememberSaveable { mutableStateOf(false) }
    var withoutMilk by rememberSaveable { mutableStateOf(false) }
    var pickup by rememberSaveable { mutableStateOf(false) }
    var grid by rememberSaveable { mutableStateOf(true) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var preferences by rememberSaveable(stateSaver = MenuPreferences.saver) { mutableStateOf(MenuPreferences()) }
    val keyboard = LocalSoftwareKeyboardController.current
    val catalog = products
    val results=remember(appliedQuery,serverMatches,catalog,hot,withoutMilk,sort,preferences) {
        val matching=catalog.filter {
            it.available && (appliedQuery.isBlank() || (serverMatches?.contains(it.id) ?: "${it.name} ${it.description} ${it.category.title}".contains(appliedQuery,true))) &&
                (!hot || it.category==Category.Coffee) && (!withoutMilk || (it.isDrink && !it.hasMilk)) && preferences.matches(it)
        }
        when(sort) { 1->matching.sortedBy { it.price }; 2->matching.sortedByDescending { it.price }; 3->matching.sortedBy { it.name }; else->matching }
    }
    fun clearFilters() {
        hot = false
        withoutMilk = false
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
                        background = if (filters || preferences.count > 0) style.Well else style.Canvas,
                        onClick = { filters = !filters; keyboard?.hide() }
                    )
                },
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                keyboardActions=KeyboardActions(onSearch={store.rememberSearch(query);keyboard?.hide()}))
        }
        item {
            AltTitle("История", "Очистить", store::clearSearchHistory)
            if(ui.settings.searchHistory.isEmpty()) Text("Здесь появятся ваши запросы",color=style.Muted,fontSize=14.sp)
            else LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(ui.settings.searchHistory) { term -> AltChip(term) {query=term} }
            }
        }
        item {
            LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                item { AltChip("Рядом") {onMap()} }
                item { AltChip("Без молока",withoutMilk) {withoutMilk=!withoutMilk} }
                item { AltChip("С собой",pickup) {pickup=!pickup;if(pickup)onPickup()} }
                item { AltChip("Горячее",hot) {hot=!hot} }
            }
            if(filters) {
                AltEntrance {
                    Column(Modifier.padding(top=16.dp).background(style.Well,style.Radius).padding(16.dp),
                        verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("Фильтры меню",color=style.Ink,fontSize=20.sp)
                        MenuPreferenceFields(preferences) { preferences = it }
                        Text("«Рядом» открывает карту кофеен. «С собой» выбирает самовывоз в заказе.",
                            color=style.Muted,fontSize=14.sp)
                        if (preferences.count > 0 || hot || withoutMilk || pickup) {
                            AltChip("Сбросить фильтры", onClick = ::clearFilters)
                        }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("${results.size} результатов",Modifier.weight(1f),color=style.Ink,fontSize=16.sp)
                TextButton({sort=(sort+1)%4}) {
                    Text(listOf("По умолчанию","Сначала дешевле","Сначала дороже","По названию")[sort],fontSize=12.sp)
                }
                AltIconButton(if(grid) AltGlyph.Grid else AltGlyph.Orders,
                    if(grid) "Показать списком" else "Показать сеткой",onClick={grid=!grid})
            }
        }
        if(results.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical=32.dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Text("Такого вкуса пока нет",color=style.Ink,fontSize=24.sp)
                Text("Попробуйте «латте» или уберите фильтры",color=style.Muted,fontSize=14.sp)
                AltButton("Показать всё") { query = ""; clearFilters(); sort = 0 }
            }
        }
        if(grid) items(results.chunked(2),key={"grid-${it.first().id}"}) { row ->
            Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                row.forEach { product ->
                    AltEntrance(results.indexOf(product)%6,appliedQuery to product.id,Modifier.weight(1f)) {
                        AltProductCard(product,product.id in ui.favorites,{store.toggleFavorite(product.id)},{open(product)})
                    }
                }
                if(row.size==1) Spacer(Modifier.weight(1f))
            }
        } else items(results,key={"list-${it.id}"}) { product ->
            AltEntrance(results.indexOf(product)%6,appliedQuery to product.id) {
                AltProductCard(product,product.id in ui.favorites,{store.toggleFavorite(product.id)},{open(product)},true)
            }
        }
        item { AltTitle("Попробуйте") }
        item {
            LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(listOf("Капучино","Матча","Круассан")) { name -> AltChip(name) {query=name} }
            }
        }
        item { AltTitle("Заказывали раньше") }
        val previous=customer.orders.flatMap {it.lines}.distinctBy {it.productId}.take(4)
        if(previous.isEmpty()) item { Text("После первого заказа здесь появятся ваши напитки",color=style.Muted,fontSize=14.sp) }
        else items(previous,key={"previous-${it.productId}"}) { line ->
            AltProductCard(line.product,line.productId in ui.favorites,{store.toggleFavorite(line.productId)},{open(line.product)},true)
        }
    }
}
