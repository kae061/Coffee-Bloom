package kg.coffeebloom.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

/** A shaded illustration; horizontal gestures tilt the cup without stealing vertical scrolling. */
@Composable
internal fun BloomCup(product: Product, options: DrinkOptions, modifier: Modifier = Modifier,
    interactive: Boolean = false, dark: Boolean = false) {
    val style = LocalBloomStyle.current
    val motion = altMotionEnabled()
    val time = rememberBrewTime()
    var tilt by remember(product.id) { mutableFloatStateOf(0f) }
    val rotation by animateFloatAsState(if (motion) tilt else 0f, altSpring(), label = "cup tilt")
    val scale by animateFloatAsState(when(options.size) { CupSize.Small -> 1f; CupSize.Medium -> 1.03f; CupSize.Large -> 1.06f }, altSpring(), label = "cup size")
    val coffee by animateColorAsState(when {
        product.id == "matcha" -> Color(0xFF738C4C)
        !product.hasMilk -> Color(0xFF422A1E)
        options.milk == Milk.Oat -> Color(0xFFB8966B)
        options.milk == Milk.Coconut -> Color(0xFFD0B596)
        else -> Color(0xFFB47C50)
    }, label = "coffee colour")
    val foam by animateFloatAsState(when (options.foam) {
        FoamLevel.Light -> .03f
        FoamLevel.Regular -> .07f
        FoamLevel.Extra -> .12f
    }, altSpring(), label = "coffee foam")
    val drag = if (interactive && motion) Modifier.draggable(
        state = rememberDraggableState { delta -> tilt = (tilt + delta * .12f).coerceIn(-18f, 18f) },
        orientation = Orientation.Horizontal,
        onDragStopped = { tilt = 0f }
    ) else Modifier
    Box(modifier.then(drag).semantics {
        contentDescription = "${product.name}, ${options.volume(product)} мл"
    }) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            // Concentric translucent ellipses give a soft contact shadow without a bitmap.
            for (i in 8 downTo 1) {
                val spread = i * .009f
                drawOval(if (dark) Color.Black.copy(alpha = .018f) else style.Emerald.copy(alpha = .012f),
                    Offset(w * (.16f - spread), h * (.88f - spread * .12f)),
                    Size(w * (.67f + spread * 2), h * (.07f + spread * .24f)))
            }
            if (product.category == Category.Coffee) {
                for (i in 0..2) {
                    val wave = sin(time.value * 1.4f + i).toFloat()
                    val x = w * (.36f + i * .12f)
                    val steam = Path().apply {
                        moveTo(x, h * .19f)
                        cubicTo(x - w * .06f * wave, h * .12f,
                            x + w * .08f * wave, h * .05f, x + w * .03f * wave, h * .01f)
                    }
                    drawPath(steam, (if (dark) Color.White else style.Emerald).copy(alpha = .18f),
                        style = Stroke(w * .009f, cap = StrokeCap.Round))
                }
            }
        }
        Box(Modifier.matchParentSize().graphicsLayer {
            rotationY = rotation
            rotationZ = if (motion) sin(time.value * .8f).toFloat() * 1.4f else 0f
            translationY = if (motion) sin(time.value * 1.2f).toFloat() * 3.dp.toPx() else 0f
            cameraDistance = 12f * density
            scaleX = scale
            scaleY = scale
        }) {
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                // Ceramic handle sits behind the body, with a darker inner wall.
                drawOval(Brush.horizontalGradient(listOf(Color(0xFFB3B9A9), Color(0xFFF7F4E9), Color.White)),
                    Offset(w * .66f, h * .37f), Size(w * .27f, h * .32f))
                drawOval(if (dark) style.Hero else style.Cream,
                    Offset(w * .72f, h * .425f), Size(w * .14f, h * .20f))
                val body = Path().apply {
                    moveTo(w * .16f, h * .30f)
                    lineTo(w * .76f, h * .30f)
                    cubicTo(w * .76f, h * .61f, w * .75f, h * .80f, w * .65f, h * .85f)
                    quadraticTo(w * .46f, h * .94f, w * .27f, h * .85f)
                    cubicTo(w * .17f, h * .80f, w * .16f, h * .60f, w * .16f, h * .30f)
                    close()
                }
                drawPath(body, Brush.horizontalGradient(listOf(
                    Color(0xFFC8CCBD), Color(0xFFF4F2E9), Color.White, Color(0xFFE6E7DD), Color(0xFFADB8A7))))
                clipPath(body) {
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF7D927E).copy(alpha = .18f))))
                    drawOval(Color.White.copy(alpha = .46f), Offset(w * .22f, h * .31f), Size(w * .08f, h * .42f))
                }
                drawOval(Color(0xFFE8E8DD), Offset(w * .145f, h * .22f), Size(w * .63f, h * .20f))
                drawOval(Color(0xFFABB19E), Offset(w * .17f, h * .24f), Size(w * .58f, h * .16f))
                drawOval(Brush.verticalGradient(listOf(coffee, coffee.copy(red = (coffee.red * .65f)))),
                    Offset(w * .185f, h * .265f), Size(w * .55f, h * .13f))
                if (product.hasMilk) {
                    val crema = Color(0xFFF3E2BF)
                    drawOval(crema.copy(alpha = .65f), Offset(w * .20f, h * .28f), Size(w * .52f, h * foam))
                    // Small rosetta follows the ellipse of the drink's surface.
                    for (i in 0..5) {
                        val width = w * (.24f - i * .027f)
                        drawOval(crema, Offset(w * .46f - width / 2, h * (.30f + i * .011f)),
                            Size(width, h * .018f))
                    }
                    drawLine(crema, Offset(w * .46f, h * .30f), Offset(w * .48f, h * .377f), w * .008f, StrokeCap.Round)
                }
                drawArc(Color.White.copy(alpha = .8f), 185f, 155f, false,
                    Offset(w * .145f, h * .22f), Size(w * .63f, h * .20f), style = Stroke(w * .011f))
            }
            Text("bloom.", Modifier.align(Alignment.Center).padding(top = 48.dp, end = 20.dp),
                color = style.Hero, fontFamily = DisplayFont, fontSize = 24.sp)
        }
    }
}
