package kg.coffeebloom.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = BloomApplication::class)
class DrinkFlowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectedSizeIsPassedToTheCartWithItsPrice() {
        var selected: CartLine? = null
        compose.setContent {
            CompositionLocalProvider(LocalBloomMotion provides false) {
                MaterialTheme(colorScheme = AltStyle.colors) {
                    AltCustomizerScreen(seedProducts.first(), emptyList(), {}, { selected = it }, {}, null, {})
                }
            }
        }
        compose.onAllNodes(hasScrollToIndexAction()).onFirst()
            .performScrollToNode(hasText("M · 300 мл · +20 сом"))
        compose.onNodeWithText("M · 300 мл · +20 сом").performScrollTo().performClick()
        compose.onNodeWithText("Добавить").performClick()
        compose.runOnIdle {
            assertEquals(CupSize.Medium, selected!!.options.size)
            assertEquals(240, selected!!.unitPrice)
        }
    }

    @Test fun secondTapOpensCartInsteadOfAddingTheSameCupAgain() {
        var additions = 0
        var opened = false
        var cart by mutableStateOf(emptyList<CartLine>())
        compose.setContent {
            CompositionLocalProvider(LocalBloomMotion provides false) {
                MaterialTheme(colorScheme = AltStyle.colors) {
                    AltCustomizerScreen(seedProducts.first(), cart, {}, { additions++; cart = listOf(it) },
                        { opened = true }, null, {})
                }
            }
        }
        compose.onNodeWithText("Добавить").performClick()
        compose.onNodeWithText("В корзину").performClick()
        compose.runOnIdle { assertEquals(1, additions); assertTrue(opened) }
    }

    @Test fun unavailableProductCannotBeAdded() {
        compose.setContent {
            CompositionLocalProvider(LocalBloomMotion provides false) {
                MaterialTheme(colorScheme = AltStyle.colors) {
                    AltCustomizerScreen(seedProducts.first().copy(available = false), emptyList(), {},
                        { fail("Unavailable drink was added") }, {}, null, {})
                }
            }
        }
        compose.onNodeWithText("Нет в наличии").assertIsNotEnabled()
    }
}
