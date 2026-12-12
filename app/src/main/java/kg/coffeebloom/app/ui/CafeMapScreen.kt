package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONException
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
import java.io.IOException

private const val CAFE_LAYER = "bishkek-cafe-points"
private const val CAFE_SOURCE = "bishkek-cafes"
private const val MAP_STYLE = "https://tiles.openfreemap.org/styles/dark"
private const val OSM_CREDIT = "https://www.openstreetmap.org/copyright"

private data class Cafe(val id: String, val name: String, val address: String, val hours: String, val point: LatLng) {
    val openingHours = CafeOpeningHours.parse(hours)
}
private data class CafeDirectory(val geoJson: String, val cafes: List<Cafe>, val snapshot: String)

private suspend fun loadDirectory(context: Context): CafeDirectory? = withContext(Dispatchers.IO) {
    try {
        val geoJson = context.assets.open("bishkek-cafes.geojson").bufferedReader().use { it.readText() }
        val document = JSONObject(geoJson)
        val features = document.getJSONArray("features")
        val cafes = List(features.length()) { index ->
            val feature = features.getJSONObject(index)
            val properties = feature.getJSONObject("properties")
            val coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates")
            Cafe(properties.getString("id"), properties.getString("name"), properties.optString("address"),
                properties.optString("hours"), LatLng(coordinates.getDouble(1), coordinates.getDouble(0)))
        }
        CafeDirectory(geoJson, cafes, document.optString("snapshot"))
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }
}

@Composable
internal fun CafeMapScreen(onBack: () -> Unit, notice: (String) -> Unit, workData: WorkCafeData, onRetry: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    var search by rememberSaveable { mutableStateOf("") }
    var openOnly by rememberSaveable { mutableStateOf(false) }
    var workMask by rememberSaveable { mutableIntStateOf(0) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var directory by remember { mutableStateOf<CafeDirectory?>(null) }
    LaunchedEffect(context) {
        directory = loadDirectory(context)
        loaded = true
    }
    val data = directory
    val now by rememberClock(15_000L)
    val statuses = remember(data, now) {
        data?.cafes.orEmpty().associate { it.id to (it.openingHours?.statusAt(now) ?: CafeHoursStatus.Unknown) }
    }
    val visibleIds = remember(statuses, openOnly, workData, workMask) {
        workCafeMapIds(statuses, openOnly, workData, workMask)
    }
    val workFiltersActive = workMask != 0 && workData.byId.keys.any(statuses::containsKey)
    val selected = remember(data, selectedId, visibleIds) {
        data?.cafes?.firstOrNull { it.id == selectedId && (visibleIds == null || it.id in visibleIds) }
    }
    LaunchedEffect(selected?.id) {
        if (selected != null) list.scrollToItem(0)
    }
    val matches = remember(data, search, visibleIds) {
        val query = search.trim()
        data?.cafes.orEmpty().filter {
            (visibleIds == null || it.id in visibleIds) &&
                (it.name.contains(query, ignoreCase = true) || it.address.contains(query, ignoreCase = true))
        }
    }

    fun openLink(uri: Uri) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            notice("На устройстве нет приложения для этой ссылки")
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (data == null) {
            SheetHeader("Кофейни Бишкека", onBack)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (loaded) Text("Каталог кофеен недоступен", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else CircularProgressIndicator(Modifier.size(28.dp))
            }
        } else {
            Box(Modifier.weight(1.5f).fillMaxWidth()) {
                CafeBasemap(data, selected, visibleIds, { focus.clearFocus(); selectedId = it }, Modifier.matchParentSize())
                Surface(Modifier.align(Alignment.TopCenter).padding(top = 8.dp), color = MaterialTheme.colorScheme.background, shape = CircleShape) {
                    SheetHeader("Кофейни Бишкека", onBack)
                }
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(MaterialTheme.colorScheme.surface)) {
                Box(Modifier.align(Alignment.Center).padding(vertical = 8.dp).size(32.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selected != null) {
                    item("selected", "selected-cafe") {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(selected.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                if (selected.address.isNotBlank()) Text(selected.address, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(statuses.getValue(selected.id).label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (selected.hours.isNotBlank()) Text("Часы из каталога · ${selected.hours}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(workData.byId[selected.id]?.describe() ?: "Условия для работы неизвестны", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton({
                                    val route = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
                                        .appendQueryParameter("api", "1")
                                        .appendQueryParameter("destination", "${selected.point.latitude},${selected.point.longitude}")
                                        .build()
                                    openLink(route)
                                }) { Text("Построить маршрут") }
                            }
                        }
                    }
                }
                item("search", "search") {
                    Column {
                        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
                            label = { Text("Название или адрес") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                        FilterChip(openOnly, { openOnly = !openOnly; focus.clearFocus() },
                            label = { Text("Открыто сейчас") })
                        WorkCafeFilterControls(workData, statuses.keys, workMask, {
                            workMask = it
                            focus.clearFocus()
                        }, onRetry)
                        Text(cafeHoursSource(data.snapshot), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (matches.isEmpty()) item("empty", "message") {
                    Text(when {
                        workFiltersActive -> "По этим условиям кофейни не найдены"
                        openOnly -> "По запросу нет кофеен, открытых по расписанию"
                        else -> "Ничего не найдено"
                    }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (openOnly || workFiltersActive) {
                        TextButton({
                            openOnly = false
                            workMask = 0
                        }) { Text("Сбросить фильтры") }
                    }
                }
                items(matches, key = Cafe::id, contentType = { "cafe" }) { cafe ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                        focus.clearFocus()
                        selectedId = cafe.id
                    }
                        .padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(cafe.name, color = if (cafe.id == selectedId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        if (cafe.address.isNotBlank()) Text(cafe.address, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        Text(statuses.getValue(cafe.id).label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            TextButton({ openLink(Uri.parse(OSM_CREDIT)) }, Modifier.align(Alignment.End)) {
                Text("Каталог © OpenStreetMap contributors", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun CafeBasemap(directory: CafeDirectory, selected: Cafe?, visibleIds: Set<String>?, onSelect: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val select by rememberUpdatedState(onSelect)
    val filter = remember(visibleIds) { cafeLayerFilter(visibleIds) }
    val currentFilter by rememberUpdatedState(filter)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var showError by remember { mutableStateOf(false) }
    var styleReady by remember { mutableStateOf(false) }
    var attempts by remember { mutableIntStateOf(0) }
    val mapView = remember(context) {
        MapLibre.getInstance(context.applicationContext)
        MapView(context, MapLibreMapOptions.createFromAttributes(context, null).textureMode(true)).apply { onCreate(null) }
    }

    DisposableEffect(mapView, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        val failureListener = MapView.OnDidFailLoadingMapListener { if (!styleReady) showError = true }
        mapView.addOnDidFailLoadingMapListener(failureListener)
        lifecycle.addObserver(observer)
        mapView.getMapAsync { readyMap ->
            readyMap.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(42.8746, 74.5698), 12.1))
            readyMap.addOnMapClickListener { point ->
                val pixel = readyMap.projection.toScreenLocation(point)
                val radius = 16 * context.resources.displayMetrics.density
                val area = RectF(pixel.x - radius, pixel.y - radius, pixel.x + radius, pixel.y + radius)
                val id = readyMap.queryRenderedFeatures(area, CAFE_LAYER).firstOrNull()?.getStringProperty("id")
                id?.let(select)
                id != null
            }
            map = readyMap
        }
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.removeOnDidFailLoadingMapListener(failureListener)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(map, attempts, directory) {
        val readyMap = map ?: return@LaunchedEffect
        readyMap.setStyle(Style.Builder().fromUri(MAP_STYLE)) { style ->
            style.addSource(GeoJsonSource(CAFE_SOURCE, directory.geoJson))
            style.addLayer(CircleLayer(CAFE_LAYER, CAFE_SOURCE).withProperties(
                circleColor(Color.rgb(140, 205, 110)), circleRadius(6f),
                circleStrokeColor(Color.rgb(25, 35, 29)), circleStrokeWidth(1.5f)
            ).withFilter(currentFilter))
            styleReady = true
            showError = false
        }
        delay(12_000)
        if (!styleReady) showError = true
    }
    LaunchedEffect(map, styleReady, filter) {
        if (styleReady) map?.style?.getLayerAs<CircleLayer>(CAFE_LAYER)?.setFilter(filter)
    }
    LaunchedEffect(map, selected?.id) {
        if (selected != null) map?.animateCamera(CameraUpdateFactory.newLatLngZoom(selected.point, 16.0))
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        if (!styleReady) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (showError) {
                        Text("Карта недоступна", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton({
                            showError = false
                            attempts++
                        }) { Text("Повторить") }
                    } else CircularProgressIndicator(Modifier.size(28.dp))
                }
            }
        }
    }
}
