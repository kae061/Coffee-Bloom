package kg.coffeebloom.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProfileScreen(
    customer: Customer, phone: String, onName: (String) -> Unit,
    onCard: () -> Unit, onTables: () -> Unit, onBloom: () -> Unit, onSignOut: () -> Unit
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(customer.name) }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Профиль")
        PageList {
            item {
                Heading(customer.name.ifBlank { "Гость Coffee Bloom" })
            }
            item {
                Panel {
                    LabelValue("Телефон", phone)
                    TextButton({ name = customer.name; editing = true }) { Text("Изменить имя") }
                }
            }
            item {
                ActionRow("Coffee Bloom Club", customer.points.toString() + " баллов · чашек: " + customer.cups, onBloom)
            }
            item {
                ActionRow("Столики", "План зала, бронь и дозаказ", onTables)
            }
            item {
                ActionRow("Оплата", if (customer.demoCard) Payment.DemoCard.title else "Добавить демо-карту", onCard)
            }
            item {
                TextButton(onSignOut) { Text("Выйти из профиля") }
            }
        }
    }
    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Ваше имя") },
            text = { OutlinedTextField(name, { name = it.take(48) }, label = { Text("Имя") }, singleLine = true) },
            confirmButton = { TextButton({ onName(name.trim()); editing = false }) { Text("Сохранить") } },
            dismissButton = { TextButton({ editing = false }) { Text("Отмена") } }
        )
    }
}

@Composable
internal fun TablesScreen(
    store: BloomStore, currentTable: Int?, onBack: () -> Unit, onScan: () -> Unit,
    onClearTable: () -> Unit, notice: (String) -> Unit
) {
    var pickup by rememberSaveable { mutableStateOf<Long?>(null) }
    var selection by rememberSaveable { mutableStateOf<Int?>(null) }
    var sample by rememberSaveable { mutableStateOf(false) }
    val now by rememberClock(30_000)
    val data = store.data
    val start = pickup ?: now
    val own = data.bookings.filter { it.owner == data.phone && it.endsAt > now }.sortedBy(Booking::startsAt)
    Column(Modifier.fillMaxSize()) {
        PageHeader("Кофейня", onBack)
        PageList {
            item { Heading("Столики") }
            item {
                Panel {
                    SectionTitle("Дозаказ к столику")
                    if (currentTable == null) {
                        Quiet("Отсканируйте QR на столике, чтобы отправить заказ к нему.")
                        PrimaryButton("Сканировать QR", Modifier.fillMaxWidth(), onClick = onScan)
                    } else {
                        Quiet("Следующий заказ будет подан к столу №$currentTable.")
                        TextButton(onClearTable) { Text("Переключить на самовывоз") }
                    }
                    TextButton({ sample = true }) { Text("Пример QR для стола №1") }
                }
            }
            item {
                Panel {
                    SectionTitle("Бронь на один час")
                    SlotPicker(pickup, { pickup = it }, step = 30, lead = 1, beforeClose = 60)
                    Quiet(if (pickup == null) "На плане показана доступность на ближайший час." else "Выберите столик на выбранный час.")
                }
            }
            item {
                Panel {
                    SectionTitle("План зала")
                    tables.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { table ->
                                TableTile(table, data.isTableFree(table.number, start), selection == table.number,
                                    Modifier.weight(1f)) { selection = table.number }
                            }
                        }
                    }
                    val table = selection
                    val time = pickup
                    PrimaryButton("Забронировать", Modifier.fillMaxWidth(),
                        table != null && time != null && data.isTableFree(table, time)) {
                        if (table != null && time != null) {
                            if (store.book(table, time)) {
                                selection = null
                                notice("Столик забронирован")
                            } else notice("Столик или время уже недоступны")
                        }
                    }
                }
            }
            if (own.isNotEmpty()) item { SectionTitle("Мои брони") }
            items(own, key = { it.table.toString() + ":" + it.startsAt }) { booking ->
                Panel {
                    LabelValue("Стол №" + booking.table, shopDateTime(booking.startsAt))
                    TextButton({ store.cancelBooking(booking); notice("Бронь отменена") }) { Text("Отменить бронь") }
                }
            }
        }
    }
    if (sample) {
        AlertDialog(
            onDismissRequest = { sample = false },
            title = { Text("QR стола №1") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    QrImage(TABLE_PREFIX + "1", "Пример QR стола №1")
                    Quiet(TABLE_PREFIX + "1")
                }
            },
            confirmButton = { TextButton({ sample = false }) { Text("Закрыть") } }
        )
    }
}

@Composable
private fun TableTile(table: Table, free: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val container = when {
        selected && free -> Forest
        free -> SoftGreen
        else -> Tint
    }
    val foreground = if (selected && free) CardPaper else Ink
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(container)
            .clickable(enabled = free, role = Role.Button, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("№" + table.number, fontFamily = DisplayFont, fontSize = 24.sp, color = foreground)
        Text(table.area + " · " + table.seats, color = foreground)
        Text(if (free) "Свободен" else "Занят", color = foreground, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun TableScanScreen(onBack: () -> Unit, onTable: (Int) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var processing by remember { mutableStateOf(false) }
    fun useCode(raw: String) {
        val code = raw.trim()
        val number = code.takeIf { it.startsWith(TABLE_PREFIX, ignoreCase = true) }
            ?.drop(TABLE_PREFIX.length)?.toIntOrNull()
        val table = tables.firstOrNull { it.number == number }
        if (table == null) error = "Этот QR не относится к столикам Coffee Bloom." else onTable(table.number)
    }
    val scope = rememberCoroutineScope()
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { photo ->
        if (photo != null) {
            processing = true
            scope.launch {
                val code = withContext(Dispatchers.Default) { readQr(photo) }
                processing = false
                if (code == null) error = "QR не распознан. Подойдите ближе или введите код." else useCode(code)
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Столики", onBack)
        PageList(Modifier.imePadding()) {
            item { Heading("Заказать к столику") }
            item {
                Panel {
                    Quiet("Сфотографируйте QR-код на столе или введите его вручную.")
                    PrimaryButton(if (processing) "Распознаём QR…" else "Открыть камеру", Modifier.fillMaxWidth(), !processing) {
                        error = null
                        try {
                            camera.launch(null)
                        } catch (_: ActivityNotFoundException) {
                            error = "Камера недоступна. Введите код вручную."
                        }
                    }
                    OutlinedTextField(input, { input = it.take(48); error = null }, Modifier.fillMaxWidth(),
                        label = { Text("Код столика") }, placeholder = { Text(TABLE_PREFIX + "1") },
                        singleLine = true, isError = error != null)
                    TextButton({ useCode(input) }, enabled = input.isNotBlank() && !processing) { Text("Выбрать столик") }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

private fun readQr(bitmap: Bitmap): String? = runCatching {
    val image = if (bitmap.config == Bitmap.Config.HARDWARE) {
        bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return@runCatching null
    } else bitmap
    val width = image.width
    val height = image.height
    val pixels = IntArray(width * height)
    image.getPixels(pixels, 0, width, 0, 0, width, height)
    QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))).text
}.getOrNull()

@Composable
internal fun ClubScreen(store: BloomStore, customer: Customer, onBack: () -> Unit, onCard: () -> Unit, notice: (String) -> Unit) {
    var recipient by rememberSaveable { mutableStateOf("") }
    var recipientError by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var confirmation by rememberSaveable { mutableStateOf<String?>(null) }
    val data = store.data
    val sent = data.gifts.filter { it.sender == data.phone }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        PageHeader("Профиль", onBack)
        PageList(Modifier.imePadding()) {
            item { Heading("Coffee Bloom Club") }
            item {
                Panel {
                    SectionTitle("Баллы")
                    LabelValue("На вашем счёте", customer.points.toString(), emphasize = true)
                    Quiet("Возвращаем 5% баллами после получения. Один балл равен одному сому, оплатить можно до половины заказа.")
                }
            }
            item {
                Panel {
                    SectionTitle("Абонемент на кофе")
                    LabelValue("Доступно чашек", customer.cups.toString(), emphasize = true)
                    Quiet("5 чашек классического кофе. В корзине можно использовать одну чашку за заказ. Добавки оплачиваются отдельно.")
                    PrimaryButton("5 чашек · " + som(CUP_PACK_PRICE), Modifier.fillMaxWidth()) {
                        if (customer.demoCard) confirmation = "pass" else onCard()
                    }
                }
            }
            item {
                Panel {
                    SectionTitle("Подарить кофе")
                    Quiet("Чашка классического кофе для друга. Демо-код можно активировать в профиле получателя на этом устройстве.")
                    PhoneField(
                        value = recipient,
                        onValueChange = {
                            recipient = it
                            recipientError = null
                        },
                        label = "Телефон получателя",
                        error = recipientError
                    )
                    PrimaryButton("Подарить · " + som(GIFT_PRICE), Modifier.fillMaxWidth(), recipient.isNotBlank()) {
                        val phone = normalizePhone(recipient)
                        when {
                            phone == null -> recipientError = "Проверьте номер получателя"
                            phone == data.phone -> recipientError = "Укажите номер друга"
                            !customer.demoCard -> onCard()
                            else -> confirmation = phone
                        }
                    }
                }
            }
            items(sent, key = Gift::id) { gift ->
                Panel {
                    LabelValue("Подарок " + gift.recipient, if (gift.used) "Активирован" else "Ждёт активации")
                    if (!gift.used) {
                        Quiet(gift.code)
                        TextButton({
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, "Кофе в подарок от Coffee Bloom\n" + gift.code)
                            context.startActivity(Intent.createChooser(send, "Поделиться подарком"))
                        }) { Text("Поделиться кодом") }
                    }
                }
            }
            item {
                Panel {
                    SectionTitle("Активировать подарок")
                    OutlinedTextField(code, { code = it.take(100) }, Modifier.fillMaxWidth(),
                        label = { Text("Код подарка") }, singleLine = true)
                    PrimaryButton("Активировать", Modifier.fillMaxWidth(), code.isNotBlank()) {
                        if (store.redeemGift(code)) {
                            code = ""
                            notice("Чашка добавлена на ваш счёт")
                        } else notice("Код недоступен для этого профиля")
                    }
                }
            }
        }
    }
    confirmation?.let { purchase ->
        val pass = purchase == "pass"
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(if (pass) "Купить 5 чашек?" else "Подарить чашку кофе?") },
            text = { Text(som(if (pass) CUP_PACK_PRICE else GIFT_PRICE) + " · Демо-оплата без списания денег.") },
            confirmButton = {
                TextButton({
                    if (pass) {
                        if (store.buyPass()) notice("Абонемент пополнен на 5 чашек")
                    } else if (store.buyGift(purchase) != null) {
                        recipient = ""
                        notice("Код подарка готов")
                    }
                    confirmation = null
                }) { Text("Подтвердить") }
            },
            dismissButton = { TextButton({ confirmation = null }) { Text("Отмена") } }
        )
    }
}
