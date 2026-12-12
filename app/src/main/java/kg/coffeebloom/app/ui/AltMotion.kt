package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import android.provider.Settings
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal fun <T> altSpring() = spring<T>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow
)

internal val LocalBloomMotion = staticCompositionLocalOf { true }

@Composable
internal fun altMotionEnabled(): Boolean = LocalBloomMotion.current

@Composable
internal fun rememberSystemMotionEnabled(): Boolean {
    val context = LocalContext.current
    val resolver = context.contentResolver
    fun enabled() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    var motion by remember(context) { mutableStateOf(enabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { motion = enabled() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return motion
}

@Composable
internal fun rememberBrewTime(): State<Float> {
    val motion = altMotionEnabled()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return produceState(0f, motion, resumed) {
        value = 0f
        if (motion && resumed) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { value = (it - start) / 1_000_000_000f }
        }
    }
}

@Composable
internal fun Modifier.altTap(label: String? = null, selected: Boolean? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val motion = altMotionEnabled()
    val scale = animateFloatAsState(if (pressed && motion) .96f else 1f, altSpring(), label = "alt press")
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .then(if (selected != null) Modifier.semanticsSelected(selected) else Modifier)
        .clickable(source, indication = androidx.compose.material3.ripple(), role = Role.Button,
            onClickLabel = label, onClick = onClick)
}

@Composable
internal fun AltEntrance(index: Int = 0, identity: Any = Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = altMotionEnabled()
    val progress = remember(identity) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(identity, motion) {
        if (motion) {
            delay(index.coerceAtMost(6) * 45L)
            progress.animateTo(1f, altSpring())
        } else progress.snapTo(1f)
    }
    Box(modifier.graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * 24.dp.toPx()
    }) { content() }
}

@Composable
internal fun Modifier.altPulse(identity: Any): Modifier {
    val motion = altMotionEnabled()
    val scale = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(identity) {
        if (!first && motion) {
            scale.snapTo(1.045f)
            scale.animateTo(1f, altSpring())
        }
        first = false
    }
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}
