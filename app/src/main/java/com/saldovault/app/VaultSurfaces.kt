package com.saldovault.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal val vaultShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

// Decorative linework is independent of account values. It carries no chart semantics.
@Composable internal fun BalancePanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = vaultShapes.extraLarge,
        color = Color(0xFF10273B), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().drawBehind {
            val rtl = layoutDirection == LayoutDirection.Rtl
            val end = if (rtl) 0f else size.width
            drawRect(Brush.linearGradient(listOf(Color(0xFF102239), Color(0xFF104D51)),
                Offset(size.width - end, 0f), Offset(end, size.height)))
            val origin = Offset(end, -12.dp.toPx())
            repeat(13) {
                drawCircle(Color(0xFFF4D397).copy(alpha = .17f - it * .011f),
                    (36 + 7 * it).dp.toPx(), origin, style = Stroke(.8.dp.toPx()))
            }
        }.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ProvideTextStyle(MaterialTheme.typography.bodyMedium) { content() }
        }
    }
}

@Composable internal fun VaultGlyph(icon: Int, gold: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = vaultShapes.small, color = if (gold) colors.tertiaryContainer else colors.primaryContainer) {
        Icon(painterResource(icon), null, Modifier.padding(9.dp).size(19.dp),
            tint = if (gold) colors.onTertiaryContainer else colors.onPrimaryContainer)
    }
}

@Composable internal fun EmptyPanel(icon: Int, text: String) {
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VaultGlyph(icon)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
    }
}

// Wrap the entire trailing value under its label before allowing a number to wrap.
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ValueLine(label: String, value: String, valueModifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface, emphasized: Boolean = false) {
    FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.35f) 1 else 2) {
        Text(label, Modifier.padding(end = 12.dp).align(Alignment.CenterVertically),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, valueModifier.align(Alignment.CenterVertically), textAlign = TextAlign.End,
            style = if (emphasized) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            color = color)
    }
}

@Composable internal fun PanelHeading(icon: Int, text: String, gold: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VaultGlyph(icon, gold)
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
    }
}
