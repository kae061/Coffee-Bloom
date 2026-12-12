package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*
import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun UsualDrinkCard(
    line: CartLine,
    onOrder: () -> Unit,
    modifier: Modifier = Modifier,
    alternative: Boolean = false
) {
    val style = LocalBloomStyle.current
    val titleColor = if (alternative) style.Ink else MaterialTheme.colorScheme.onSurface
    val secondaryColor = if (alternative) style.Muted else MaterialTheme.colorScheme.onSurfaceVariant
    val priceColor = if (alternative) style.Emerald else MaterialTheme.colorScheme.primary
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(if (alternative) style.Surface else MaterialTheme.colorScheme.surface)
            .clickable(onClickLabel = "В корзину", role = Role.Button, onClick = onOrder)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Photo(line.productId, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Мой обычный", color = titleColor, fontWeight = FontWeight.Bold)
            Text(line.product.name, color = titleColor)
            Text(line.summary, color = secondaryColor, fontSize = 12.sp)
            Text("В корзину · ${som(line.unitPrice)}", color = priceColor, fontWeight = FontWeight.SemiBold)
        }
    }
}
