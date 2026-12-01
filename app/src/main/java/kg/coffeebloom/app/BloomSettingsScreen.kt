package kg.coffeebloom.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun BloomSettingsScreen(store: BloomStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = store.settings
    var origin by rememberSaveable { mutableStateOf(store.apiOrigin.orEmpty()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPermission by rememberSaveable { mutableStateOf<String?>(null) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    fun configure() = BloomBackground.configure(context, settings)
    fun enableReminder(kind: String) {
        if (kind == "morning") settings.setMorning(true) else {
            settings.setOrders(true)
            store.data.customer?.orders?.filter { !it.completed }?.forEach { BloomBackground.scheduleOrder(context, it) }
        }
        configure()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val kind = pendingPermission
        pendingPermission = null
        permissionDenied = !granted
        if (granted && kind != null) enableReminder(kind)
    }
    fun reminder(kind: String, value: Boolean) {
        if (!value) {
            if (kind == "morning") settings.setMorning(false) else settings.setOrders(false)
            configure()
        } else if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingPermission = kind
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else enableReminder(kind)
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        AltPageHeader("Настройки", onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            item {
                Panel {
                    SectionTitle("Оформление")
                    BloomTheme.entries.forEach { theme ->
                        Row(Modifier.fillMaxWidth().heightIn(min=56.dp)
                            .selectable(settings.theme == theme,role=Role.RadioButton,onClick={settings.chooseTheme(theme)}),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            RadioButton(settings.theme == theme, onClick = null)
                            Text(theme.title,Modifier.padding(start=12.dp))
                        }
                    }
                    Quiet("Выбор сохранится после перезапуска.")
                }
            }
            item {
                Panel {
                    SectionTitle("Напоминания")
                    SettingSwitch("Утренний кофе", settings.morningReminder) { reminder("morning", it) }
                    Quiet("Около 09:00 по Бишкеку. Android может перенести уведомление для экономии батареи.")
                    SettingSwitch("Время получения заказа", settings.orderReminders) { reminder("orders", it) }
                    Quiet("Для локальных демо-заказов — по выбранному времени. Пуши реальной кофейни подключаются отдельно.")
                    if (permissionDenied) Text("Разрешите уведомления в настройках Android, чтобы получать напоминания.",
                        color = MaterialTheme.colorScheme.error)
                }
            }
            item {
                Panel {
                    SectionTitle("Меню и синхронизация")
                    Quiet("Меню читается из SQLite и доступно без сети. Обновления загружаются с API Coffee Bloom.")
                    OutlinedTextField(origin, { origin = it.take(240); error = null }, Modifier.fillMaxWidth(),
                        label = { Text("Адрес API") }, placeholder = { Text("https://coffee.example.com") },
                        singleLine = true, isError = error != null,
                        supportingText = { Text(error ?: "Для USB-пилота: http://127.0.0.1:8000") })
                    Button(onClick = {
                        if (!store.saveApiOrigin(origin)) error = "Укажите HTTPS-адрес сервера без пути. Локальный HTTP доступен в debug."
                        else { origin = store.apiOrigin.orEmpty(); store.syncMenu() }
                    }, enabled = !store.syncing) {
                        Text(if (store.syncing) "Обновляем меню…" else "Сохранить адрес и обновить")
                    }
                    store.syncMessage?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    val lastSync = store.lastSync
                    Quiet(if (lastSync == 0L) "Пока используется сохранённое меню" else "Обновлено: ${shopDateTime(lastSync)}")
                    SettingSwitch("Обновлять меню по Wi-Fi", settings.backgroundSync) {
                        if (it && store.apiOrigin == null) error = "Сначала сохраните адрес API"
                        else { settings.setSync(it); configure() }
                    }
                    Quiet("Примерно раз в 6 часов в сети без тарификации. Выключение отменяет фоновую задачу.")
                }
            }
            store.saveError?.let { message -> item {
                Panel {
                    Text(message, color = MaterialTheme.colorScheme.error)
                    Button(store::retrySave) { Text("Повторить сохранение") }
                }
            } }
            item {
                Quiet("Coffee Bloom · Kotlin / Jetpack Compose\nОплата и локальные статусы заказов работают в демо-режиме.")
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).toggleable(checked,role=Role.Switch,onValueChange=onChange)
        .semantics(mergeDescendants=true) {}, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}
