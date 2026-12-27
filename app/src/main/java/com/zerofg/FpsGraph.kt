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
private val Generated = Color(0xFFFF9800)
private val Total = Color(0xFF42A5F5)

/** One second of measurements. */
data class FpsSample(val real: Float, val generated: Float, val total: Float)

/** Last 60 seconds of FPS: real frames (green), generated frames (orange) and the total (blue). */
@Composable
fun FpsGraph(samples: List<FpsSample>, latency: Float, showReal: Boolean, modifier: Modifier = Modifier) {
    val now = samples.lastOrNull() ?: FpsSample(0f, 0f, 0f)
    Column(modifier.background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(10.dp)).padding(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showReal) Text(tr("Real", "Asli") + " %.0f".format(now.real), color = Real, style = MaterialTheme.typography.labelSmall)
            Text("FG %.0f".format(now.generated), color = Generated, style = MaterialTheme.typography.labelSmall)
            Text("Total %.0f".format(now.total), color = Total, style = MaterialTheme.typography.labelSmall)
        }
        Text(tr("Latency", "Latensi") + " %.0f ms".format(latency), color = Color.White, style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.width(220.dp).height(56.dp)) {
            val top = maxOf(60f, samples.maxOfOrNull { maxOf(it.real, it.total) } ?: 0f)
            val step = size.width / 59
            fun point(i: Int, fps: Float) = Offset(i * step, size.height * (1 - fps / top))
            drawLine(Color.Gray.copy(alpha = 0.4f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
            for (i in 1 until samples.size) {
                val a = samples[i - 1]
                val b = samples[i]
                drawLine(Total, point(i - 1, a.total), point(i, b.total), 2.dp.toPx())
                drawLine(Generated, point(i - 1, a.generated), point(i, b.generated), 2.dp.toPx())
                if (showReal) drawLine(Real, point(i - 1, a.real), point(i, b.real), 2.dp.toPx())
            }
        }
    }
}
