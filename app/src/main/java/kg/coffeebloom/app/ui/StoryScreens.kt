package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private data class StoryPage(val photo: String, val title: String, val body: String)

private val welcomePages = listOf(
    StoryPage("hero", "Кофе к твоему времени", "Выбери напиток, настрой его под себя и закажи к нужному времени."),
    StoryPage("iced_latte", "Забери по пути", "Выбери самовывоз или отсканируй QR на столике, если уже в кофейне."),
    StoryPage("cappuccino", "20% до первой бесплатной чашки уже зачислено", "Получай отметку за каждый оплаченный и полученный заказ с классическим кофе.")
)

private val loyaltyPages = listOf(
    StoryPage("cappuccino", "Больше визитов — больше бонусов", "Возвращаем 5% баллами за полученный заказ."),
    StoryPage("cheesecake", "Кофе для себя и друзей", "Накопи отметки на первую чашку или подари кофе другу в Coffee Bloom Club.")
)

@Composable
internal fun OnboardingStory(steps: Int, onSkip: () -> Unit, onMenu: () -> Unit) {
    BloomStory(welcomePages, onSkip, "Открыть меню", onMenu, steps = steps)
}

@Composable
internal fun LoyaltyStory(onClose: () -> Unit, onClub: () -> Unit) {
    BloomStory(loyaltyPages, onClose, "Открыть Coffee Bloom Club", onClub)
}

@Composable
private fun BloomStory(
    pages: List<StoryPage>, onClose: () -> Unit, finishLabel: String, onFinish: () -> Unit, steps: Int? = null
) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val page = pages[index]
    val last = index == pages.lastIndex
    val progress = remember(index) { Animatable(if (last) 1f else 0f) }
    val entrance = remember(index) { Animatable(0f) }
    LaunchedEffect(index) {
        coroutineScope {
            launch { entrance.animateTo(1f, tween(270, easing = FastOutSlowInEasing)) }
            if (!last) launch {
                progress.animateTo(1f, tween(7000, easing = LinearEasing))
                index++
            }
        }
    }
    val movePage by rememberUpdatedState<(Int) -> Unit>({ delta ->
        index = (index + delta).coerceIn(0, pages.lastIndex)
    })
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(Unit) {
        var distance = 0f
        detectHorizontalDragGestures(onDragStart = { distance = 0f }, onDragEnd = {
            if (distance > 56.dp.toPx()) movePage(-1)
            else if (distance < -56.dp.toPx()) movePage(1)
        }) { change, amount ->
            change.consume()
            distance += amount
        }
    }) {
        Photo(page.photo, Modifier.matchParentSize().graphicsLayer {
            alpha = entrance.value
            scaleX = 1f + .04f * (1f - entrance.value)
            scaleY = scaleX
        })
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
            MaterialTheme.colorScheme.background.copy(alpha = .45f), MaterialTheme.colorScheme.background.copy(alpha = .28f), MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background
        ))))
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.indices.forEach { position ->
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant)) {
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f)
                            scaleX = when {
                                position < index -> 1f
                                position == index -> progress.value
                                else -> 0f
                            }
                        }.background(MaterialTheme.colorScheme.onSurface, CircleShape))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (index > 0) {
                    IconButton({ movePage(-1) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Предыдущая сторис") }
                }
                Spacer(Modifier.weight(1f))
                if (steps != null) TextButton(onClose) { Text("Пропустить", color = MaterialTheme.colorScheme.onSurface) }
                else IconButton(onClose) { Icon(Icons.Filled.Close, "Закрыть сторис") }
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.graphicsLayer {
                translationY = 20.dp.toPx() * (1f - entrance.value)
                alpha = entrance.value
            }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (last && steps != null) WelcomeCupProgress(steps)
                val title = if (last && steps != null && steps != 1) "Твой прогресс к первой чашке" else page.title
                Text(title, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(page.body, fontSize = 16.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
            PrimaryButton(if (last) finishLabel else "Далее", Modifier.fillMaxWidth().height(56.dp)) {
                if (last) onFinish() else movePage(1)
            }
        }
    }
}

@Composable
internal fun WelcomeCupProgress(steps: Int) {
    val palette = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(WELCOME_CUP_STEPS) { position ->
                Box(Modifier.weight(1f).height(8.dp)
                    .background(if (position < steps) palette.primary else palette.outlineVariant, CircleShape))
            }
        }
        Quiet(if (steps >= WELCOME_CUP_STEPS) "Первая чашка заработана"
            else "${steps * 100 / WELCOME_CUP_STEPS}% до первой бесплатной чашки")
    }
}
