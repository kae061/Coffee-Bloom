package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*
import kg.coffeebloom.app.R

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ProfileSection(val title: String) {
    Loyalty("Программа лояльности"), Promo("Промокод"), About("О нас"),
    Documents("Правовые документы")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileScreen(
    customer: Customer, phone: String?, onBack: () -> Unit, onSignIn: () -> Unit, onName: (String) -> Unit,
    onCard: () -> Unit, onTables: () -> Unit, onInfo: (ProfileSection) -> Unit, onLocation: () -> Unit,
    onOnboarding: () -> Unit, onOrders: () -> Unit, onSignOut: () -> Unit
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(customer.name) }
    var showLanguage by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
            Text("Профиль", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurface, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            IconButton(onBack, Modifier.align(Alignment.CenterEnd), colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Icon(Icons.Filled.Close, "Закрыть профиль")
            }
        }
        PageList {
            item("account", "account") {
                Box {
                    val decoration = MaterialTheme.colorScheme.secondary
                    Canvas(Modifier.matchParentSize().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        drawCircle(decoration, 34.dp.toPx(), Offset(size.width, size.height * .16f))
                        drawCircle(decoration.copy(alpha = .75f), 21.dp.toPx(), Offset(0f, size.height * .74f))
                    }
                    Column(Modifier.fillMaxWidth().heightIn(min = 240.dp).padding(horizontal = 16.dp, vertical = 32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (phone == null) "Войдите или зарегистрируйтесь" else customer.name.ifBlank { "Coffee Bloom" },
                            color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(phone ?: "Чтобы оформлять заказы и копить баллы", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(24.dp))
                        if (phone == null) PrimaryButton("Войти", Modifier.fillMaxWidth().height(56.dp), onClick = onSignIn)
                        else PrimaryButton("Изменить имя", Modifier.fillMaxWidth().height(56.dp)) { name = customer.name; editing = true }
                    }
                }
            }
            item("profile-actions", "links") {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp)) {
                    ProfileLink("Адрес кофейни", Icons.Filled.Place, onLocation)
                    ProfileLink(ProfileSection.Loyalty.title, Icons.Filled.Favorite, { onInfo(ProfileSection.Loyalty) })
                    ProfileLink(ProfileSection.Promo.title, Icons.Filled.Star, { onInfo(ProfileSection.Promo) })
                    ProfileLink(ProfileSection.About.title, Icons.Filled.Info, { onInfo(ProfileSection.About) })
                    ProfileLink(ProfileSection.Documents.title, Icons.AutoMirrored.Filled.List, { onInfo(ProfileSection.Documents) })
                    ProfileLink("Язык приложения", Icons.Filled.Settings, { showLanguage = true })
                    ProfileLink("Знакомство с Coffee Bloom", Icons.Filled.Star, onOnboarding, last = true)
                }
            }
            if (phone != null) {
                item("customer-actions", "links") {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp)) {
                        ProfileLink("Мои заказы", Icons.AutoMirrored.Filled.List, onOrders)
                        ProfileLink("Столики", Icons.Filled.Place, onTables)
                        ProfileLink(if (customer.demoCard) Payment.DemoCard.title else "Способ оплаты", Icons.Filled.Settings, onCard)
                        ProfileLink("Выйти из профиля", Icons.Filled.Close, onSignOut, last = true)
                    }
                }
            }
        }
    }
    if (showLanguage) {
        BloomBottomSheet(onDismiss = { showLanguage = false }) { close ->
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                Text("Выберите язык", Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp),
                    color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                ProfileLink("Русский", Icons.Filled.Settings, close, last = true)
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
private fun ProfileLink(label: String, icon: ImageVector, onClick: () -> Unit, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, Modifier.weight(1f).padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
        Text("›", Modifier.padding(end = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 24.sp)
    }
    if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun ProfileInfoScreen(
    section: ProfileSection, signedIn: Boolean, onClose: () -> Unit, onClub: () -> Unit,
    onSignIn: () -> Unit, redeem: (String) -> Boolean
) {
    val palette = MaterialTheme.colorScheme
    var openQuestion by rememberSaveable { mutableIntStateOf(-1) }
    var code by rememberSaveable { mutableStateOf("") }
    var codeResult by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.bloomSheet().imePadding()) {
        SheetHeader(section.title, onClose)
        PageList(Modifier.weight(1f)) {
            when (section) {
                ProfileSection.Loyalty -> item("loyalty-faq", "faq") {
                    val information = listOf(
                        "Как начисляются баллы?" to "После получения заказа возвращаем 5% баллами. Один балл равен одному сому.",
                        "Как списываются баллы при оплате заказа?" to "Включите списание при оформлении. Баллами можно оплатить до половины заказа.",
                        "Как воспользоваться абонементом?" to "В клубе можно приобрести пять чашек. При оформлении примените одну чашку к классическому кофе.",
                        "Как подарить кофе?" to "Выберите подарок в клубе и поделитесь кодом с получателем.",
                        "Где ввести код на кофе?" to "Откройте «Промокод» в профиле или в корзине и введите подарочный код."
                    )
                    Column(Modifier.clip(RoundedCornerShape(24.dp)).background(palette.surface).padding(horizontal = 16.dp)) {
                        information.forEachIndexed { index, (question, answer) ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable {
                                openQuestion = if (openQuestion == index) -1 else index
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Text(question, Modifier.weight(1f).padding(end = 8.dp), color = palette.onSurface)
                                Icon(if (openQuestion == index) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null,
                                    tint = palette.onSurfaceVariant)
                            }
                            if (openQuestion == index) Quiet(answer, Modifier.padding(bottom = 12.dp))
                            if (index < information.lastIndex) HorizontalDivider(color = palette.outlineVariant)
                        }
                    }
                }
                ProfileSection.Promo -> item("promo", "form") {
                    Panel {
                        SectionTitle("Введите код")
                        OutlinedTextField(code, { code = it.take(100); codeResult = null }, Modifier.fillMaxWidth(),
                            label = { Text("Подарочный код") }, singleLine = true)
                        codeResult?.let { Quiet(it) }
                    }
                }
                ProfileSection.About -> item("about", "information") {
                    Column {
                        Column(Modifier.fillMaxWidth().padding(vertical = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(painterResource(R.drawable.bloom_icon), null, Modifier.size(80.dp).clip(RoundedCornerShape(20.dp)))
                            Text("Coffee\nBloom", color = palette.onSurface, textAlign = TextAlign.Center, fontFamily = DisplayFont,
                                fontSize = 58.sp, lineHeight = 54.sp, modifier = Modifier.padding(top = 12.dp))
                        }
                        Panel {
                            SectionTitle("Кофейня в Бишкеке")
                            Quiet("Самовывоз и заказ к столику каждый день с 08:00 до 20:00.")
                        }
                    }
                }
                ProfileSection.Documents -> item("documents", "information") {
                    Panel {
                        SectionTitle("Демонстрационная версия")
                        Quiet("Профиль и история заказов хранятся на устройстве. SMS не отправляются, деньги не списываются.")
                    }
                }
            }
        }
        when (section) {
            ProfileSection.Loyalty -> PrimaryButton("Открыть Coffee Bloom Club",
                Modifier.fillMaxWidth().padding(12.dp).height(56.dp), onClick = onClub)
            ProfileSection.Promo -> PrimaryButton("Активировать", Modifier.fillMaxWidth().padding(12.dp).height(56.dp), code.isNotBlank()) {
                if (!signedIn) onSignIn() else if (redeem(code)) {
                    code = ""
                    codeResult = "Чашка добавлена на ваш счёт"
                } else codeResult = "Код недоступен для этого профиля"
            }
            else -> Unit
        }
    }
}

@Composable
internal fun LocationScreen(table: Int?, onBack: () -> Unit, onPickup: () -> Unit, onTables: () -> Unit, onMap: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    var pickup by rememberSaveable { mutableStateOf(true) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Canvas(Modifier.matchParentSize().background(palette.surfaceVariant)) {
                val step = 32.dp.toPx()
                val rows = (size.height / step).toInt()
                val columns = (size.width / step).toInt()
                repeat(rows + 1) { row -> drawLine(palette.outlineVariant, Offset(0f, row * step), Offset(size.width, row * step)) }
                repeat(columns + 1) { column -> drawLine(palette.outlineVariant, Offset(column * step, 0f), Offset(column * step, size.height)) }
                drawRect(palette.surface, Offset(size.width * .17f, size.height * .38f), Size(size.width * .66f, size.height * .26f))
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 58.dp, top = 12.dp)
                .clip(CircleShape).background(palette.surface).padding(2.dp)) {
                listOf("Доставка", "С собой").forEachIndexed { index, label ->
                    val selected = pickup == (index == 1)
                    Text(label, Modifier.weight(1f).clip(CircleShape).background(if (selected) palette.primary else palette.surface)
                        .clickable(role = Role.Tab) { pickup = index == 1 }.padding(vertical = 10.dp),
                        color = if (selected) palette.background else palette.onSurface, textAlign = TextAlign.Center)
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp)) {
                IconButton(onBack) { Icon(Icons.Filled.Close, "Закрыть") }
            }
            if (pickup) {
                Text("Карта кофеен", Modifier.align(Alignment.Center).clip(CircleShape).background(palette.background)
                    .clickable(role = Role.Button, onClick = onMap).padding(horizontal = 16.dp, vertical = 12.dp),
                    color = palette.onSurface, fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(palette.background)
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).size(32.dp, 4.dp).background(palette.onSurfaceVariant, CircleShape))
            if (pickup) {
                Text("Бишкек", Modifier.background(palette.surface, CircleShape).padding(horizontal = 14.dp, vertical = 10.dp), color = palette.onSurface)
                ActionRow("Coffee Bloom", "Бишкек · 08:00–20:00", onPickup)
                ActionRow("К столику", table?.let { "Стол №$it" } ?: "План зала и QR", onTables)
                PrimaryButton("Выбрать кофейню", Modifier.fillMaxWidth().height(56.dp), onClick = onPickup)
            } else {
                SectionTitle("Доставка")
                Quiet("В Coffee Bloom доступны самовывоз и заказ к столику.")
                PrimaryButton("Выбрать самовывоз", Modifier.fillMaxWidth().height(56.dp)) { pickup = true }
            }
        }
    }
}

@Composable
internal fun TablesScreen(
    store: BloomViewModel, currentTable: Int?, onBack: () -> Unit, onScan: () -> Unit,
    onClearTable: () -> Unit, notice: (String) -> Unit, onSignIn: () -> Unit, signedIn: Boolean
) {
    var pickup by rememberSaveable { mutableStateOf<Long?>(null) }
    var selection by rememberSaveable { mutableStateOf<Int?>(null) }
    var sample by rememberSaveable { mutableStateOf(false) }
    var bookingMode by rememberSaveable { mutableStateOf(false) }
    val now by rememberClock(30_000)
    val ui by store.state.collectAsStateWithLifecycle()
    val data = ui.data
    val start = pickup ?: now
    val own = data.bookings.filter { it.owner == data.phone && it.endsAt > now }.sortedBy(Booking::startsAt)
    Column(Modifier.bloomSheet()) {
        SheetHeader("Столики", onBack)
        Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OptionChip("Дозаказ", !bookingMode) { bookingMode = false }
            OptionChip("Бронь", bookingMode) { bookingMode = true }
        }
        PageList(Modifier.weight(1f)) {
            if (!bookingMode) item("table-order", "panel") {
                Panel {
                    SectionTitle("Дозаказ к столику")
                    if (currentTable == null) {
                        Quiet("Отсканируйте QR на столике, чтобы отправить заказ к нему.")
                    } else {
                        Quiet("Следующий заказ будет подан к столу №$currentTable.")
                        TextButton(onClearTable) { Text("Переключить на самовывоз") }
                    }
                    TextButton({ sample = true }) { Text("Пример QR для стола №1") }
                }
            }
            if (bookingMode) item("table-time", "panel") {
                Panel {
                    SectionTitle("Бронь на один час")
                    SlotPicker(pickup, { pickup = it }, step = 30, lead = 1, beforeClose = 60)
                    Quiet(if (pickup == null) "На плане показана доступность на ближайший час." else "Выберите столик на выбранный час.")
                }
            }
            if (bookingMode) item("table-layout", "plan") {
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
                }
            }
            if (bookingMode && own.isNotEmpty()) item("bookings", "title") { SectionTitle("Мои брони") }
            items(if (bookingMode) own else emptyList(), key = { it.table.toString() + ":" + it.startsAt },
                contentType = { "booking" }) { booking ->
                Panel {
                    LabelValue("Стол №" + booking.table, shopDateTime(booking.startsAt))
                    TextButton({ store.cancelBooking(booking); notice("Бронь отменена") }) { Text("Отменить бронь") }
                }
            }
        }
        val action = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(56.dp)
        if (bookingMode) {
            val table = selection
            val time = pickup
            PrimaryButton("Забронировать", action, table != null && time != null && data.isTableFree(table, time)) {
                if (table != null && time != null) {
                    if (!signedIn) onSignIn()
                    else if (store.book(table, time)) {
                        selection = null
                        notice("Столик забронирован")
                    } else notice("Столик или время уже недоступны")
                }
            }
        } else {
            PrimaryButton(if (currentTable == null) "Сканировать QR" else "Сканировать другой столик", action, onClick = onScan)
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
    val palette = MaterialTheme.colorScheme
    val container = when {
        selected && free -> palette.primary
        free -> palette.surfaceVariant
        else -> palette.background
    }
    val foreground = if (selected && free) palette.background else palette.onSurface
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(container)
            .clickable(enabled = free, role = Role.Button, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("№" + table.number, fontFamily = DisplayFont, fontSize = 24.sp, color = foreground)
        Text(table.area + " · " + table.seats, color = foreground)
        Text(
            if (free) "Свободен" else "Занят",
            color = if (free && !selected) palette.primary else foreground,
            fontWeight = FontWeight.Medium
        )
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
        PageList {
            item("scan-title", "title") { Heading("Заказать к столику") }
            item("scan-code", "form") {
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
internal fun ClubScreen(store: BloomViewModel, customer: Customer, onBack: () -> Unit, onCard: () -> Unit, notice: (String) -> Unit) {
    var recipient by rememberSaveable { mutableStateOf("") }
    var recipientError by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var confirmation by rememberSaveable { mutableStateOf<String?>(null) }
    val ui by store.state.collectAsStateWithLifecycle()
    val data = ui.data
    val sent = data.gifts.filter { it.sender == data.phone }
    val context = LocalContext.current
    Column(Modifier.bloomSheet().imePadding()) {
        SheetHeader("Coffee Bloom Club", onBack)
        PageList(Modifier.imePadding()) {
            item("club-balance", "panel") {
                Panel {
                    SectionTitle("Баллы")
                    WelcomeCupProgress(customer.welcomeCupSteps)
                    LabelValue("На вашем счёте", customer.points.toString(), emphasize = true)
                    Quiet("Возвращаем 5% баллами после получения. Один балл равен одному сому, оплатить можно до половины заказа.")
                }
            }
            item("club-subscription", "panel") {
                Panel {
                    SectionTitle("Абонемент на кофе")
                    LabelValue("Доступно чашек", customer.cups.toString(), emphasize = true)
                    Quiet("5 чашек классического кофе. В корзине можно использовать одну чашку за заказ. Добавки оплачиваются отдельно.")
                    PrimaryButton("5 чашек · " + som(CUP_PACK_PRICE), Modifier.fillMaxWidth()) {
                        if (customer.demoCard) confirmation = "pass" else onCard()
                    }
                }
            }
            item("club-gift", "panel") {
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
            items(sent, key = Gift::id, contentType = { "gift" }) { gift ->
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
            item("club-redeem", "panel") {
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
