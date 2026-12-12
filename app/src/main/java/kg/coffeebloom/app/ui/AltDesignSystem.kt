package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

internal class BloomVisuals(dark: Boolean = false) {
    val Canvas = if(dark) Color(0xFF131D18) else Color(0xFFF5F3ED)
    val Surface = if(dark) Color(0xFF202E26) else Color(0xFFFFFFFF)
    val Emerald = if(dark) Color(0xFFACD993) else Color(0xFF083B32)
    val OnEmerald = if(dark) Color(0xFF132419) else Color.White
    val Hero = Color(0xFF083B32)
    val Sage = Color(0xFFA3BE7A)
    val Ink = if(dark) Color(0xFFF0F4EB) else Color(0xFF182723)
    val Muted = if(dark) Color(0xFFBDCCBE) else Color(0xFF5A6A62)
    val Well = if(dark) Color(0xFF2D3B31) else Color(0xFFECEEE8)
    val Gold = if(dark) Color(0xFFE7C373) else Color(0xFF996612)
    val Cream = if(dark) Color(0xFF344033) else Color(0xFFEDE5D6)
    val Hairline = if(dark) Color(0xFF4A5B4B) else Color(0xFFD8DED5)
    val Radius = RoundedCornerShape(24.dp)
    val colors = (if(dark) darkColorScheme() else lightColorScheme()).copy(primary = Emerald, onPrimary = OnEmerald, background = Canvas,
        onBackground = Ink, surface = Surface, onSurface = Ink, surfaceVariant = Well,
        onSurfaceVariant = Muted, secondary = Emerald, onSecondary = Surface,
        secondaryContainer = Sage, onSecondaryContainer = Emerald,
        surfaceContainer = Canvas, surfaceContainerHigh = Well,
        outline = Muted, outlineVariant = Hairline)
}

internal val AltStyle = BloomVisuals()
internal val AltDarkStyle = BloomVisuals(true)
internal val LocalBloomWide = staticCompositionLocalOf { 2 }
internal val LocalBloomStyle = staticCompositionLocalOf { AltStyle }

internal fun Modifier.semanticsSelected(value: Boolean) = semantics { selected = value }

internal enum class AltGlyph { Menu, Search, Bag, Home, Place, Orders, Heart, Profile, Back, Arrow, Plus, Grid, Filter, Star, Fire, Close, Check }

@Composable
internal fun AltIcon(glyph: AltGlyph, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, filled: Boolean = false) {
    Canvas(modifier.size(24.dp)) {
        val u = size.minDimension / 24f
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        val stroke = Stroke(1.5f * u, cap = StrokeCap.Round)
        fun line(x: Float, y: Float, x2: Float, y2: Float) = drawLine(color, p(x, y), p(x2, y2), 1.5f * u, StrokeCap.Round)
        fun path(vararg points: Float) {
            val shape = Path().apply {
                moveTo(points[0] * u, points[1] * u)
                for (i in 2 until points.size step 2) lineTo(points[i] * u, points[i + 1] * u)
            }
            drawPath(shape, color, style = stroke)
        }
        when (glyph) {
            AltGlyph.Menu -> { line(4f, 6f, 20f, 6f); line(4f, 12f, 20f, 12f); line(4f, 18f, 15f, 18f) }
            AltGlyph.Search -> { drawCircle(color, 7f * u, p(10f, 10f), style = stroke); line(15f, 15f, 21f, 21f) }
            AltGlyph.Bag -> { path(5f, 8f, 19f, 8f, 21f, 21f, 3f, 21f, 5f, 8f); drawArc(color, 180f, 180f, false, p(8f, 2f), Size(8f*u, 12f*u), style=stroke) }
            AltGlyph.Home -> { path(3f, 11f, 12f, 3f, 21f, 11f); path(6f, 10f, 6f, 21f, 18f, 21f, 18f, 10f); path(10f, 21f, 10f, 15f, 14f, 15f, 14f, 21f) }
            AltGlyph.Place -> { val s = Path().apply { moveTo(12*u, 22*u); cubicTo(-3*u, 7*u, 7*u, 0f, 12*u, 2*u); cubicTo(17*u, 0f, 27*u, 7*u, 12*u, 22*u) }; drawPath(s, color, style=stroke); drawCircle(color, 2.5f*u, p(12f, 9f), style=stroke) }
            AltGlyph.Orders -> { path(6f, 3f, 18f, 3f, 18f, 21f, 15f, 19f, 12f, 21f, 9f, 19f, 6f, 21f, 6f, 3f); line(9f, 8f, 15f, 8f); line(9f, 12f, 15f, 12f) }
            AltGlyph.Heart -> { val s = Path().apply { moveTo(12*u, 21*u); cubicTo(-8*u, 8*u, 6*u, -3*u, 12*u, 6*u); cubicTo(18*u, -3*u, 32*u, 8*u, 12*u, 21*u) }; if (filled) drawPath(s, color) else drawPath(s, color, style=stroke) }
            AltGlyph.Profile -> { drawCircle(color, 4f*u, p(12f, 7f), style=stroke); drawArc(color, 180f, 180f, false, p(3f, 13f), Size(18*u, 16*u), style=stroke) }
            AltGlyph.Back -> { line(20f, 12f, 4f, 12f); path(10f, 5f, 3f, 12f, 10f, 19f) }
            AltGlyph.Arrow -> { line(4f, 12f, 20f, 12f); path(14f, 5f, 21f, 12f, 14f, 19f) }
            AltGlyph.Plus -> { line(5f, 12f, 19f, 12f); line(12f, 5f, 12f, 19f) }
            AltGlyph.Grid -> { for(x in listOf(3f,14f)) for(y in listOf(3f,14f)) drawRoundRect(color,p(x,y),Size(7*u,7*u),style=stroke) }
            AltGlyph.Filter -> { for(y in listOf(6f,12f,18f)) line(3f,y,21f,y); drawCircle(color,2*u,p(8f,6f)); drawCircle(color,2*u,p(16f,12f)); drawCircle(color,2*u,p(9f,18f)) }
            AltGlyph.Star -> { val s=Path(); for(i in 0..9) { val a=(i*36-90)*Math.PI/180; val r=if(i%2==0) 10f else 4.5f; val x=(12+cos(a)*r).toFloat()*u; val y=(12+sin(a)*r).toFloat()*u; if(i==0)s.moveTo(x,y) else s.lineTo(x,y) }; s.close(); drawPath(s,color) }
            AltGlyph.Fire -> { val s=Path().apply { moveTo(12*u,2*u); cubicTo(23*u,12*u,23*u,21*u,12*u,22*u); cubicTo(1*u,21*u,2*u,13*u,7*u,9*u); lineTo(8*u,14*u); close() }; drawPath(s,color,style=stroke) }
            AltGlyph.Close -> { line(6f,6f,18f,18f); line(6f,18f,18f,6f) }
            AltGlyph.Check -> path(4f,12f,9f,18f,20f,5f)
        }
    }
}

@Composable
internal fun AltIconButton(glyph: AltGlyph, label: String, modifier: Modifier = Modifier, filled: Boolean = false,
    color: Color = MaterialTheme.colorScheme.primary, background: Color = Color.Transparent, onClick: () -> Unit) {
    Box(modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(CircleShape).background(background)
        .altTap(label, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        AltIcon(glyph, color = color, filled = filled)
    }
}

@Composable
internal fun AltButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val style = LocalBloomStyle.current
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).clip(CircleShape).background(style.Emerald)
        .altTap(onClick = onClick).padding(start = 24.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = style.OnEmerald, fontWeight = FontWeight.Medium, fontSize = 16.sp)
        Box(Modifier.size(40.dp).background(style.Surface.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
            AltIcon(AltGlyph.Arrow, color = style.OnEmerald)
        }
    }
}

@Composable
internal fun AltChip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    val style = LocalBloomStyle.current
    val background by androidx.compose.animation.animateColorAsState(
        if (selected) style.Emerald else style.Surface, label = "chip surface")
    Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(background)
        .altTap(selected = selected, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment=Alignment.Center) {
        Text(text, color=if(selected) style.OnEmerald else style.Ink, fontSize=14.sp)
    }
}

@Composable
internal fun DesignModeSwitch(alternative: Boolean, onClick: () -> Unit) {
    val style = LocalBloomStyle.current
    Box(Modifier.heightIn(min = 48.dp).clip(CircleShape)
        .background(if (alternative) style.Well else MaterialTheme.colorScheme.surfaceVariant).altTap(onClick=onClick)
        .padding(horizontal=16.dp, vertical=12.dp)) {
        Text(if(alternative) "Оформление: Bloom · сменить" else "Оформление: классическое · сменить",
            color=if(alternative) style.Emerald else MaterialTheme.colorScheme.onSurface, fontSize=14.sp, fontWeight=FontWeight.Medium)
    }
}
