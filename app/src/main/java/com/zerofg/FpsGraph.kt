package com.zerofg

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Real = Color(0xFF3DDC84)
private val Generated = Color(0xFF42A5F5)

/** Last 60 seconds of FPS: real frames (green) and framegen output (blue). */
@Composable
fun FpsGraph(samples: List<Pair<Float, Float>>, latency: Float, showReal: Boolean, modifier: Modifier = Modifier) {
    val now = samples.lastOrNull() ?: (0f to 0f)
    Column(modifier.background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(10.dp)).padding(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showReal) Text(tr("Real", "Asli") + " %.0f".format(now.first), color = Real, style = MaterialTheme.typography.labelSmall)
            Text("Framegen %.0f".format(now.second), color = Generated, style = MaterialTheme.typography.labelSmall)
            Text(tr("Latency", "Latensi") + " %.0f ms".format(latency), color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
        Canvas(Modifier.width(220.dp).height(56.dp)) {
            val top = maxOf(60f, samples.maxOfOrNull { maxOf(it.first, it.second) } ?: 0f)
            val step = size.width / 59
            fun point(i: Int, fps: Float) = Offset(i * step, size.height * (1 - fps / top))
            drawLine(Color.Gray.copy(alpha = 0.4f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
            for (i in 1 until samples.size) {
                drawLine(Generated, point(i - 1, samples[i - 1].second), point(i, samples[i].second), 2.dp.toPx())
                if (showReal) drawLine(Real, point(i - 1, samples[i - 1].first), point(i, samples[i].first), 2.dp.toPx())
            }
        }
    }
}
