package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import android.content.Context
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal val DisplayFont = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))

internal val bloomColors = darkColorScheme(
    primary = Color(0xFF8CCD6E),
    onPrimary = Color(0xFF19231D),
    primaryContainer = Color(0xFF8CCD6E),
    onPrimaryContainer = Color(0xFF19231D),
    secondary = Color(0xFFFFC84E),
    onSecondary = Color(0xFF19231D),
    secondaryContainer = Color(0xFF27332F),
    onSecondaryContainer = Color(0xFFF8FCF7),
    tertiary = Color(0xFF9EB8E8),
    onTertiary = Color(0xFF19231D),
    background = Color(0xFF19231D),
    onBackground = Color(0xFFF8FCF7),
    surface = Color(0xFF222E28),
    onSurface = Color(0xFFF8FCF7),
    surfaceVariant = Color(0xFF27332F),
    onSurfaceVariant = Color(0xFFBCD0C3),
    surfaceContainer = Color(0xFF222E28),
    surfaceContainerHigh = Color(0xFF27332F),
    outline = Color(0xFF778E80),
    outlineVariant = Color(0xFF41534A)
)

private val photos = object : LruCache<String, ImageBitmap>(36 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

private val photoDecode = Mutex()
private val catalogPhotoNames = (listOf("hero", "cappuccino", "latte", "croissant", "matcha", "cheesecake") +
    products.map(Product::id)).distinct().map { "$it.jpg" }

private suspend fun loadPhoto(context: Context, name: String): ImageBitmap? {
    return photos.get(name) ?: withContext(Dispatchers.IO) {
        photoDecode.withLock {
            photos.get(name) ?: runCatching {
                context.assets.open("coffee/$name").use { input ->
                    val options = BitmapFactory.Options().apply { inScaled = false }
                    BitmapFactory.decodeStream(input, null, options)?.apply { prepareToDraw() }?.asImageBitmap()
                }
            }.getOrNull()?.also { photos.put(name, it) }
        }
    }
}

internal suspend fun preloadCatalogPhotos(context: Context) {
    catalogPhotoNames.forEach { loadPhoto(context.applicationContext, it) }
}

@Composable
internal fun Photo(name: String, modifier: Modifier = Modifier) {
    val palette = MaterialTheme.colorScheme
    val remote = productById[name]?.imageUrl
    if (remote == null) {
        CoffeeImage("$name.jpg", modifier, placeholder = palette.surfaceVariant, contentScale = ContentScale.Crop)
    } else {
        val context = LocalContext.current
        val local by produceState(photos.get("$name.jpg"), name) { value = loadPhoto(context, "$name.jpg") }
        val fallback = local?.let { BitmapPainter(it) } ?: ColorPainter(palette.surfaceVariant)
        AsyncImage(
            ImageRequest.Builder(context).data(remote).crossfade(true).build(),
            contentDescription = null,
            modifier = modifier,
            placeholder = fallback,
            error = fallback,
            contentScale = ContentScale.Crop
        )
    }
}

@Composable
internal fun CoffeeImage(name: String, modifier: Modifier, placeholder: Color, contentScale: ContentScale) {
    val context = LocalContext.current.applicationContext
    Box(modifier) {
        key(name) {
            var loading by remember { mutableStateOf(true) }
            val bitmap by produceState(photos.get(name)) { value = loadPhoto(context, name); loading = false }
            val image = bitmap
            if (image == null && placeholder != Color.Transparent) {
                Spacer(Modifier.matchParentSize().background(placeholder))
                if(!loading) Text("Без фото",Modifier.align(Alignment.Center),
                    color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=12.sp)
            } else if (image != null) {
                Image(image, contentDescription = null, Modifier.matchParentSize(), contentScale = contentScale)
            }
        }
    }
}

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(text, modifier, color = color, style = TextStyle(
        fontFamily = DisplayFont, fontSize = 36.sp, lineHeight = 36.sp, letterSpacing = (-0.8).sp
    ))
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val palette = MaterialTheme.colorScheme
    Text(text, modifier, color = palette.onSurface, fontFamily = DisplayFont, fontSize = 25.sp, lineHeight = 29.sp)
}

@Composable
internal fun Quiet(text: String, modifier: Modifier = Modifier) {
    val palette = MaterialTheme.colorScheme
    Text(text, modifier, color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun PhoneField(value: String, onValueChange: (String) -> Unit, label: String, error: String?, modifier: Modifier = Modifier) {
    val formatted = normalizePhone(value)
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(32)) },
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text("555 123 456") },
        supportingText = {
            Text(error ?: formatted ?: "Например, 555 123 456. Плюс добавится автоматически.")
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        shape = RoundedCornerShape(16.dp),
        singleLine = true,
        isError = error != null
    )
}

@Composable
internal fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val palette = MaterialTheme.colorScheme
    Button(
        onClick, modifier.heightIn(min = 48.dp), enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val highlight = animateFloatAsState(if (selected) 1f else 0f,
        tween(160, easing = FastOutSlowInEasing), label = "chip selection")
    Box(Modifier.heightIn(min = 48.dp).pressScale(interaction).clip(CircleShape).background(palette.surface)
        .selectable(selected, interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = highlight.value }.background(palette.primary))
        Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Text(label, Modifier.graphicsLayer { alpha = 1f - highlight.value }, color = palette.onSurface, fontWeight = FontWeight.Medium)
            Text(label, Modifier.clearAndSetSemantics { }.graphicsLayer { alpha = highlight.value },
                color = palette.background, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 650f), label = "press")
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@Composable
internal fun Modifier.bloomSheet(): Modifier = fillMaxSize()
    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(MaterialTheme.colorScheme.background)

@Composable
internal fun BloomBottomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.(() -> Unit) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val dismissed by rememberUpdatedState(onDismiss)
    val close = { closing = true }
    LaunchedEffect(closing) {
        progress.animateTo(if (closing) 0f else 1f, tween(260, easing = FastOutSlowInEasing))
        if (closing) dismissed()
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = .72f * progress.value }
                .background(Color.Black).clickable(interactionSource = null, indication = null,
                    onClickLabel = "Закрыть", onClick = close))
            Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 600.dp).fillMaxWidth()
                .graphicsLayer { translationY = (1f - progress.value) * size.height; alpha = progress.value }
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(palette.surface)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .navigationBarsPadding()) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp).size(32.dp, 4.dp)
                    .background(palette.onSurfaceVariant, CircleShape))
                content(close)
            }
        }
    }
}

@Composable
internal fun PageHeader(title: String, onBack: (() -> Unit)? = null) {
    val palette = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(48.dp)) {
        if (onBack != null) {
            IconButton(onBack, Modifier.align(Alignment.CenterStart), colors = IconButtonDefaults.iconButtonColors(containerColor = palette.surface)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
            }
        }
        Text(title, Modifier.align(Alignment.Center), color = palette.onSurface, fontWeight = FontWeight.Bold, fontSize = 19.sp)
    }
}

@Composable
internal fun SheetHeader(title: String, onClose: () -> Unit, leading: @Composable (() -> Unit)? = null) {
    val palette = MaterialTheme.colorScheme
    val close by rememberUpdatedState(onClose)
    Box(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 12.dp)) {
        Box(
            Modifier.align(Alignment.TopCenter).size(72.dp, 22.dp).pointerInput(Unit) {
                var distance = 0f
                detectVerticalDragGestures(
                    onDragStart = { distance = 0f },
                    onDragEnd = { if (distance > 32.dp.toPx()) close() }
                ) { change, delta ->
                    distance += delta
                    change.consume()
                }
            }, contentAlignment = Alignment.TopCenter
        ) {
            Box(Modifier.padding(top = 7.dp).size(32.dp, 4.dp).background(palette.onSurfaceVariant, CircleShape))
        }
        if (leading != null) Box(Modifier.align(Alignment.BottomStart)) { leading() }
        Text(title, Modifier.align(Alignment.Center).padding(top = 10.dp), color = palette.onSurface, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        IconButton(onClose, Modifier.align(Alignment.BottomEnd), colors = IconButtonDefaults.iconButtonColors(containerColor = palette.surface)) {
            Icon(Icons.Filled.Close, contentDescription = "Закрыть")
        }
    }
}

@Composable
internal fun PageList(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val palette = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(palette.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
internal fun LabelValue(label: String, value: String, emphasize: Boolean = false) {
    val palette = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), color = if (emphasize) palette.onSurface else palette.onSurfaceVariant,
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal)
        Text(value, color = palette.onSurface, fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
internal fun Quantity(value: Int, onChange: (Int) -> Unit, removable: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = { onChange(value - 1) },
            enabled = value > if (removable) 0 else 1,
            modifier = Modifier.size(48.dp),
            contentPadding = PaddingValues(0.dp)
        ) { Text("−", fontSize = 22.sp) }
        Text(value.toString(), Modifier.widthIn(min = 24.dp), textAlign = TextAlign.Center)
        TextButton(
            onClick = { onChange(value + 1) },
            enabled = value < 99,
            modifier = Modifier.size(48.dp),
            contentPadding = PaddingValues(0.dp)
        ) { Text("+", fontSize = 22.sp) }
    }
}

@Composable
internal fun ActionRow(title: String, subtitle: String, onClick: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(palette.surface)
            .clickable(role = Role.Button, onClick = onClick).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Quiet(subtitle)
        }
        Text("›", color = palette.primary, fontSize = 28.sp)
    }
}
