package kg.coffeebloom.app

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Paper = Color(0xFFF7EFE2)
internal val Ink = Color(0xFF2C2019)
internal val Clay = Color(0xFF96351F)
internal val Muted = Color(0xFF6A5648)
internal val Line = Color(0xFFDDCDBB)
internal val CardPaper = Color(0xFFFFF9EF)
internal val Tint = Color(0xFFF0DFCF)
internal val Forest = Color(0xFF355943)
internal val SoftGreen = Color(0xFFDCE8D9)
internal val DisplayFont = FontFamily.Serif

internal val bloomColors = lightColorScheme(
    primary = Clay,
    onPrimary = Color.White,
    primaryContainer = Tint,
    onPrimaryContainer = Ink,
    secondary = Ink,
    onSecondary = Paper,
    secondaryContainer = Tint,
    onSecondaryContainer = Ink,
    background = Paper,
    onBackground = Ink,
    surface = CardPaper,
    onSurface = Ink,
    surfaceVariant = Tint,
    onSurfaceVariant = Muted,
    outline = Muted,
    outlineVariant = Line
)

private val photos = object : LruCache<String, ImageBitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

private suspend fun loadPhoto(context: Context, name: String): ImageBitmap? = withContext(Dispatchers.IO) {
    photos.get(name) ?: runCatching {
        context.assets.open("coffee/$name.jpg").use { input ->
            BitmapFactory.decodeStream(input)?.apply { prepareToDraw() }?.asImageBitmap()
        }
    }.getOrNull()?.also { photos.put(name, it) }
}

@Composable
internal fun Photo(name: String, modifier: Modifier = Modifier, placeholder: Color = Tint) {
    val context = LocalContext.current.applicationContext
    Box(modifier) {
        key(name) {
            val bitmap by produceState(photos.get(name)) { value = loadPhoto(context, name) }
            val image = bitmap
            if (image == null) {
                Spacer(Modifier.matchParentSize().background(placeholder))
            } else {
                Image(image, contentDescription = null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier, color: Color = Ink) {
    Text(text, modifier, color = color, style = TextStyle(
        fontFamily = DisplayFont, fontSize = 36.sp, lineHeight = 37.sp, letterSpacing = (-1.2).sp
    ))
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Ink, fontFamily = DisplayFont, fontSize = 25.sp, lineHeight = 29.sp)
}

@Composable
internal fun Quiet(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun PhoneField(value: String, onValueChange: (String) -> Unit, label: String, error: String?) {
    val formatted = normalizePhone(value)
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(32)) },
        modifier = Modifier.fillMaxWidth(),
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
    Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(16.dp)) {
        Text(text, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontWeight = FontWeight.Medium) },
        shape = RoundedCornerShape(16.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = CardPaper,
            labelColor = Ink,
            selectedContainerColor = Ink,
            selectedLabelColor = Paper
        ),
        border = null
    )
}

@Composable
internal fun PageHeader(title: String, onBack: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") }
            Spacer(Modifier.width(8.dp))
        }
        Text(title, Modifier.weight(1f), color = Ink, fontFamily = DisplayFont, fontSize = 24.sp)
    }
    HorizontalDivider(color = Line)
}

@Composable
internal fun PageList(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content
    )
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardPaper).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
internal fun LabelValue(label: String, value: String, emphasize: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), color = if (emphasize) Ink else Muted,
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal)
        Text(value, color = Ink, fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium)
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
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(CardPaper)
            .clickable(role = Role.Button, onClick = onClick).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Quiet(subtitle)
        }
        Text("›", color = Clay, fontSize = 28.sp)
    }
}
