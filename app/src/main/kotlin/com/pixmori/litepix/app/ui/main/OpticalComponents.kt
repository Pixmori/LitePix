package com.pixmori.litepix.app.ui.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixmori.litepix.app.ui.theme.LocalDarkroomColors

internal val OpticalCut = CutCornerShape(topEnd = 13.dp, bottomStart = 9.dp)

@Composable
internal fun OpticalAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val optical = LocalDarkroomColors.current
    val filled = primary && enabled
    val ink = when {
        !enabled -> scheme.onSurfaceVariant
        primary -> optical.onAction
        else -> scheme.onSurface
    }
    val border = when {
        !enabled -> optical.hairline
        filled -> optical.action
        else -> optical.hairlineStrong
    }
    Row(
        modifier.heightIn(min = 48.dp).clip(OpticalCut)
            .background(if (filled) optical.action else Color.Transparent)
            .border(1.dp, border, OpticalCut)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
    ) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)) {
                content()
            }
        }
    }
}

@Composable
internal fun OpticalChoice(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val optical = LocalDarkroomColors.current
    val scheme = MaterialTheme.colorScheme
    val border = when {
        !enabled -> optical.hairline
        selected -> optical.amber
        else -> optical.hairlineStrong
    }
    val ink = when {
        !enabled -> scheme.onSurfaceVariant
        selected -> optical.accentInk
        else -> scheme.onSurface
    }
    Box(
        modifier.heightIn(min = 48.dp).clip(OpticalCut)
            .border(1.dp, border, OpticalCut)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = ink,
            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun OpticalHeader(
    title: String,
    note: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val optical = LocalDarkroomColors.current
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 64.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(30.dp).clip(OpticalCut).background(optical.amberTint)
                .border(1.dp, optical.amber, OpticalCut), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(14.dp)) {
                    drawCircle(optical.amber, radius = size.minDimension * 0.42f, style = Stroke(1.dp.toPx()))
                    drawCircle(optical.amber, radius = 2.dp.toPx())
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                note?.let { Text(it, color = optical.accentInk, fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp, letterSpacing = 0.8.sp) }
            }
            actions()
        }
        Box(Modifier.fillMaxWidth().height(1.dp)
            .background(Brush.horizontalGradient(listOf(optical.amber, optical.hairline))))
    }
}

@Composable
internal fun EmptyViewfinder(
    onPick: () -> Unit,
    enabled: Boolean,
    label: String,
    title: String = "Prepare photos for sharing"
) {
    val optical = LocalDarkroomColors.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 22.dp.toPx()
            for (i in 1..(size.width / step).toInt()) {
                val x = i * step
                drawLine(optical.hairline, Offset(x, 0f), Offset(x, size.height))
            }
            for (i in 1..(size.height / step).toInt()) {
                val y = i * step
                drawLine(optical.hairline, Offset(0f, y), Offset(size.width, y))
            }
            for (i in 1..3) drawCircle(optical.amberTint, radius = size.minDimension * (0.11f * i),
                style = Stroke(1.dp.toPx()))
            drawLine(optical.amber.copy(alpha = 0.22f), Offset(0f, center.y), Offset(size.width, center.y))
            drawLine(optical.amber.copy(alpha = 0.22f), Offset(center.x, 0f), Offset(center.x, size.height))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            OpticalAction(onPick, enabled = enabled, primary = true) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                Text(label)
            }
        }
    }
}
