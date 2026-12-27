package com.zerofg.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import com.zerofg.MAX_MULTIPLIER
import com.zerofg.NO_FPS_LIMIT
import com.zerofg.UNLIMITED

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun PageList(content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
fun SectionCard(title: String, supporting: String? = null, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                modifier = Modifier.pressBounce(),
                // No check icon, so labels are not clipped in the narrow panel.
                icon = {},
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size)
            ) { Text(label, maxLines = 1) }
        }
    }
}

@Composable
fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // The whole row is the touch target, not only the switch.
    Row(
        Modifier.fillMaxWidth().pressBounce().clip(MaterialTheme.shapes.small)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Auto, 2x-16x and Max on a slider. Applied on release, so the engine is not reconfigured while dragging. */
@Composable
fun MultiplierChoice(selected: Int, onSelect: (Int) -> Unit) {
    val options = remember { listOf(0) + (2..MAX_MULTIPLIER) + UNLIMITED }
    var position by remember(selected) { mutableFloatStateOf(options.indexOf(selected).coerceAtLeast(0).toFloat()) }
    fun value() = options[position.roundToInt()]
    Column(Modifier.fillMaxWidth()) {
        Text(when (value()) { 0 -> "Auto"; UNLIMITED -> "Max"; else -> "${value()}x" }, style = MaterialTheme.typography.labelLarge)
        Slider(position, { position = it }, valueRange = 0f..options.lastIndex.toFloat(), steps = options.size - 2,
            onValueChangeFinished = { onSelect(value()) })
    }
}

// 5 to 240 in steps of 5, plus common game and screen rates; the last entry is "no limit".
private val SOURCE_FPS = ((5..240 step 5) + listOf(48, 72, 144, 165)).distinct().sorted() + NO_FPS_LIMIT

/** Source FPS on a slider with fixed steps; applied on release. */
@Composable
fun FpsSlider(fps: Int, onSelect: (Int) -> Unit) {
    var position by remember(fps) { mutableFloatStateOf(SOURCE_FPS.indexOf(fps).coerceAtLeast(0).toFloat()) }
    fun value() = SOURCE_FPS[position.roundToInt()]
    Column(Modifier.fillMaxWidth()) {
        Text(if (value() == NO_FPS_LIMIT) "∞ FPS" else "${value()} FPS", style = MaterialTheme.typography.labelLarge)
        Slider(position, { position = it }, valueRange = 0f..SOURCE_FPS.lastIndex.toFloat(), steps = SOURCE_FPS.size - 2,
            onValueChangeFinished = { onSelect(value()) })
    }
}
