package kg.coffeebloom.app

import org.junit.Assert.*
import org.junit.Test

class OrderRulesTest {
    @Test fun phoneNormalizationAcceptsLocalAndInternationalNumbers() {
        assertEquals("+996555123456", normalizePhone("0555 123 456"))
        assertEquals("+996555123456", normalizePhone("+996 (555) 123-456"))
        assertNull(normalizePhone("+996phone"))
    }

    @Test fun threeSizesHaveDistinctCartKeysAndPrices() {
        val small = CartLine("cappuccino")
        val medium = small.copy(options = DrinkOptions(medium = true))
        val large = small.copy(options = DrinkOptions(large = true))
        assertEquals(3, setOf(small.key, medium.key, large.key).size)
        assertEquals(listOf(250, 300, 350), listOf(small.volume, medium.volume, large.volume))
        assertEquals(listOf(220, 240, 260), listOf(small.price, medium.price, large.price))
    }

    @Test fun repeatingHistoricalOrderUsesCurrentMenuPrice() {
        val historical = CartLine("cappuccino", basePrice = 100)
        assertEquals(100, historical.unitPrice)
        val cart = emptyList<CartLine>().withLine(historical)
        assertNull(cart.single().basePrice)
        assertEquals(220, cart.single().unitPrice)
    }

    @Test fun cartMergesMatchingOptionsAndLimitsQuantity() {
        val line = CartLine("latte", quantity = 98)
        val cart = listOf(line).withLine(line.copy(quantity = 5))
        assertEquals(99, cart.single().quantity)
        assertTrue(cart.withQuantityChange(line.key, -200).isEmpty())
    }

    @Test fun rewardsNeverExceedHalfTheAmountRemainingAfterCup() {
        val customer = Customer(cart = listOf(CartLine("cappuccino"), CartLine("croissant")), points = 10_000, cups = 1)
        val quote = customer.quote(true, true)
        assertEquals(220, quote.cupDiscount)
        assertEquals(85, quote.points)
        assertEquals(85, quote.total)
        assertEquals(4, quote.earned)
    }

    @Test fun onlyUnreadyUndiscountedOrdersCanBeEdited() {
        val line = CartLine("cappuccino")
        val order = Order("test", listOf(line), line.price, 1000, earnedPoints = line.price / 20)
        assertTrue(order.canEdit(999))
        assertFalse(order.canEdit(1000))
        assertFalse(order.copy(completed = true).canEdit(999))
        assertFalse(order.copy(usedBenefits = true).canEdit(999))
        assertFalse(order.copy(total = 1).canEdit(999))
    }
}
