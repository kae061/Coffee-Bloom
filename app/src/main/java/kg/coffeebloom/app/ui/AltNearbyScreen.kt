package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.RectF
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource

private data class AltCafe(val id: String, val name: String, val address: String, val hours: String, val point: LatLng) {
    val openingHours = CafeOpeningHours.parse(hours)
}
private data class AltCafeDirectory(val geoJson: String, val cafes: List<AltCafe>, val snapshot: String)

@Composable
internal fun AltNearbyScreen(onBack: () -> Unit, notice: (String) -> Unit, workData: WorkCafeData, onRetry: () -> Unit) {
    val style = LocalBloomStyle.current
    val context=LocalContext.current
    val focus = LocalFocusManager.current
    var directory by remember { mutableStateOf<AltCafeDirectory?>(null) }
    var error by remember {mutableStateOf(false)}
    var query by rememberSaveable {mutableStateOf("")}
    var openOnly by rememberSaveable { mutableStateOf(false) }
    var workMask by rememberSaveable { mutableIntStateOf(0) }
    var selectedId by rememberSaveable {mutableStateOf<String?>(null)}
    var attempt by remember {mutableIntStateOf(0)}
    LaunchedEffect(attempt) {
        val result=withContext(Dispatchers.IO) {runCatching {
            val text=context.assets.open("bishkek-cafes.geojson").bufferedReader().use {it.readText()}
            val document = JSONObject(text)
            val features = document.getJSONArray("features")
            val cafes = List(features.length()) { i ->
                val feature=features.getJSONObject(i);val properties=feature.getJSONObject("properties")
                val coordinates=feature.getJSONObject("geometry").getJSONArray("coordinates")
                AltCafe(properties.getString("id"),properties.getString("name"),properties.optString("address"),
                    properties.optString("hours"),LatLng(coordinates.getDouble(1),coordinates.getDouble(0)))
            }
            AltCafeDirectory(text, cafes, document.optString("snapshot"))
        }}
        error=result.isFailure
        result.getOrNull()?.let { directory = it }
    }
    val data = directory
    val cafes = data?.cafes.orEmpty()
    val now by rememberClock(15_000L)
    val statuses = remember(cafes, now) {
        cafes.associate { it.id to (it.openingHours?.statusAt(now) ?: CafeHoursStatus.Unknown) }
    }
    val visibleIds = remember(statuses, openOnly, workData, workMask) {
        workCafeMapIds(statuses, openOnly, workData, workMask)
    }
    val workFiltersActive = workMask != 0 && workData.byId.keys.any(statuses::containsKey)
    val selected = remember(cafes, selectedId, visibleIds) {
        cafes.firstOrNull { it.id == selectedId && (visibleIds == null || it.id in visibleIds) }
    }
    val matching = remember(cafes, query, visibleIds) {
        cafes.filter { cafe ->
            (visibleIds == null || cafe.id in visibleIds) &&
                (cafe.name.contains(query, true) || cafe.address.contains(query, true))
        }
    }
    Column(Modifier.fillMaxSize()) {
        AltPageHeader("Кофейни Бишкека",onBack)
        if(data != null) AltCafeMap(data.geoJson, selected, visibleIds, { selectedId = it }, Modifier.weight(1f).fillMaxWidth())
        else Box(Modifier.weight(1f).fillMaxWidth().background(style.Well),contentAlignment=Alignment.Center) {
            if(error) TextButton({attempt++}){Text("Каталог недоступен · повторить")}
            else Text("Загружаем кофейни…",color=style.Muted)
        }
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                        label = { Text("Название или адрес") }, singleLine = true, shape = style.Radius)
                    if (data != null) {
                        AltChip("Открыто сейчас", selected = openOnly) {
                            openOnly = !openOnly
                            focus.clearFocus()
                        }
                        WorkCafeFilterControls(workData, statuses.keys, workMask, {
                            workMask = it
                            focus.clearFocus()
                        }, onRetry)
                        Text(cafeHoursSource(data.snapshot), color = style.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if(selected!=null) item {
                val details = listOf(selected.address, statuses.getValue(selected.id).label,
                    selected.hours.takeIf { it.isNotBlank() }?.let { "Часы из каталога · $it" },
                    workData.byId[selected.id]?.describe() ?: "Условия для работы неизвестны", "Построить маршрут →")
                    .filterNotNull().filter { it.isNotBlank() }.joinToString("\n")
                AltAction(selected.name, details) {
                    val uri=Uri.parse("https://www.google.com/maps/dir/").buildUpon().appendQueryParameter("api","1")
                        .appendQueryParameter("destination","${selected.point.latitude},${selected.point.longitude}").build()
                    try {context.startActivity(Intent(Intent.ACTION_VIEW,uri))}
                    catch(_:ActivityNotFoundException){notice("Нет приложения для открытия маршрута")}
                }
            }
            if (matching.isEmpty() && data != null) item {
                Text(when {
                    workFiltersActive -> "По этим условиям кофейни не найдены"
                    openOnly -> "По запросу нет кофеен, открытых по расписанию"
                    else -> "Ничего не найдено. Попробуйте другой адрес."
                }, color = style.Muted)
                if (openOnly || workFiltersActive) {
                    TextButton({
                        openOnly = false
                        workMask = 0
                    }) { Text("Сбросить фильтры") }
                }
            }
            items(matching, key = { it.id }) { cafe ->
                val details = listOf(cafe.address, statuses.getValue(cafe.id).label)
                    .filter { it.isNotBlank() }.joinToString("\n")
                AltAction(cafe.name, details) { selectedId = cafe.id }
            }
            item {Text("Каталог и карта © OpenStreetMap contributors",color=style.Muted,style=MaterialTheme.typography.labelSmall)}
        }
    }
}

@Composable
private fun AltCafeMap(geoJson: String, selected: AltCafe?, visibleIds: Set<String>?, onSelect: (String) -> Unit, modifier: Modifier) {
    val style = LocalBloomStyle.current
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val select by rememberUpdatedState(onSelect)
    val filter = remember(visibleIds) { cafeLayerFilter(visibleIds) }
    val currentFilter by rememberUpdatedState(filter)
    var map by remember {mutableStateOf<MapLibreMap?>(null)}
    var ready by remember {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    var attempts by remember {mutableIntStateOf(0)}
    val view=remember(context) {
        MapLibre.getInstance(context.applicationContext)
        MapView(context,MapLibreMapOptions.createFromAttributes(context,null).textureMode(true)).apply {onCreate(null)}
    }
    DisposableEffect(view,lifecycle) {
        val observer=LifecycleEventObserver {_,event->when(event) {
            Lifecycle.Event.ON_START->view.onStart()
            Lifecycle.Event.ON_RESUME->view.onResume()
            Lifecycle.Event.ON_PAUSE->view.onPause()
            Lifecycle.Event.ON_STOP->view.onStop()
            else->Unit
        }}
        val listener=MapView.OnDidFailLoadingMapListener {failed=true}
        view.addOnDidFailLoadingMapListener(listener)
        lifecycle.addObserver(observer)
        view.getMapAsync {loaded->
            map=loaded
            loaded.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(42.8746,74.5698),12.1))
            loaded.addOnMapClickListener {point->
                val pixel=loaded.projection.toScreenLocation(point)
                val radius=16*context.resources.displayMetrics.density
                val id=loaded.queryRenderedFeatures(RectF(pixel.x-radius,pixel.y-radius,pixel.x+radius,pixel.y+radius),"alt-cafes")
                    .firstOrNull()?.getStringProperty("id")
                id?.let(select)
                id!=null
            }
        }
        onDispose {
            lifecycle.removeObserver(observer)
            view.removeOnDidFailLoadingMapListener(listener)
            if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))view.onPause()
            if(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))view.onStop()
            view.onDestroy()
        }
    }
    LaunchedEffect(map,attempts,geoJson) {
        val loaded=map?:return@LaunchedEffect
        ready=false;failed=false
        loaded.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/positron")) {style->
            style.addSource(GeoJsonSource("alt-directory",geoJson))
            style.addLayer(CircleLayer("alt-cafes","alt-directory").withProperties(
                circleColor(android.graphics.Color.rgb(8,59,50)),circleRadius(6f),
                circleStrokeColor(android.graphics.Color.WHITE),circleStrokeWidth(1.5f)).withFilter(currentFilter))
            ready=true;failed=false
        }
        delay(12_000)
        if(!ready)failed=true
    }
    LaunchedEffect(map, ready, filter) {
        if (ready) map?.style?.getLayerAs<CircleLayer>("alt-cafes")?.setFilter(filter)
    }
    LaunchedEffect(map,selected?.id){selected?.let {map?.animateCamera(CameraUpdateFactory.newLatLngZoom(it.point,16.0))}}
    Box(modifier) {
        AndroidView(factory={view},modifier=Modifier.fillMaxSize())
        if(!ready) Column(Modifier.matchParentSize().background(style.Well),verticalArrangement=Arrangement.Center,
            horizontalAlignment=Alignment.CenterHorizontally) {
            Text(if(failed)"Карта недоступна. Каталог доступен ниже." else "Загружаем карту…",color=style.Muted)
            if(failed)TextButton({attempts++}){Text("Повторить")}
        }
    }
}
