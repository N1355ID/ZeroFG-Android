package com.zerofg.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zerofg.app.R
import com.zerofg.tr
import com.zerofg.Config
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.snapshotFlow
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val AndroidGreen = Color(0xFF3DDC84)
private val Night = Color(0xFF03110C)
private val Glow = Color(0xFF17E858)

/** Light arcs in the top-left and bottom-right corners, matching the icon. */
private fun Modifier.swooshes() = drawBehind {
    val w = size.width
    val h = size.height
    val top = Path().apply {
        moveTo(0f, 0f); lineTo(w * 0.9f, 0f)
        cubicTo(w * 0.45f, h * 0.05f, w * 0.1f, h * 0.1f, 0f, h * 0.27f); close()
    }
    drawPath(top, Brush.linearGradient(listOf(Glow.copy(alpha = 0.8f), Glow.copy(alpha = 0.03f)),
        Offset.Zero, Offset(w * 0.4f, h * 0.14f)))
    val bottom = Path().apply {
        moveTo(w, h); lineTo(w * 0.1f, h)
        cubicTo(w * 0.55f, h * 0.95f, w * 0.9f, h * 0.9f, w, h * 0.73f); close()
    }
    drawPath(bottom, Brush.linearGradient(listOf(Glow.copy(alpha = 0.8f), Glow.copy(alpha = 0.03f)),
        Offset(w, h), Offset(w * 0.6f, h * 0.86f)))
}

/** Full-screen background that blocks touches to the page behind. */
@Composable
private fun FullScreen(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().background(Night).swooshes()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

@Composable
private fun AndroidHead(modifier: Modifier) {
    Icon(painterResource(R.drawable.ic_android_head), null, modifier, tint = AndroidGreen)
}

@Composable
private fun ZeroMark(modifier: Modifier) {
    Icon(painterResource(R.drawable.ic_zero), "ZeroFG", modifier, tint = Color.Unspecified)
}

/** Splash: the Android head drops, the ZeroFG mark rises, then the name appears. */
@Composable
fun SplashScreen(driver: String, onDone: () -> Unit) {
    val enter = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val load = remember { Animatable(0f) }
    val exit = remember { Animatable(1f) }
    val done by rememberUpdatedState(onDone)
    BackHandler {}
    LaunchedEffect(Unit) {
        launch { enter.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 90f)) }
        launch { delay(450); title.animateTo(1f, tween(500, easing = FastOutSlowInEasing)) }
        load.animateTo(1f, tween(1500, easing = FastOutSlowInEasing))
        exit.animateTo(0f, tween(300))
        done()
    }
    FullScreen(Modifier.graphicsLayer { alpha = exit.value; scaleX = 1.08f - 0.08f * exit.value; scaleY = scaleX }) {
        AndroidHead(Modifier.size(116.dp).graphicsLayer {
            val move = enter.value
            translationY = (-(1f - move) * 80).dp.toPx()
            alpha = move.coerceIn(0f, 1f)
        })
        ZeroMark(Modifier.size(225.dp, 60.dp).graphicsLayer {
            val move = enter.value
            translationY = ((1f - move) * 40).dp.toPx()
            alpha = move.coerceIn(0f, 1f)
        })
        Spacer(Modifier.height(24.dp))
        Column(
            Modifier.graphicsLayer { alpha = title.value; translationY = (1f - title.value) * 24.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Android", color = Color.White, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineMedium)
            Text(tr("Frame generation for Android", "Frame generation untuk Android"), color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(32.dp))
        LinearProgressIndicator(progress = { load.value }, modifier = Modifier.width(180.dp),
            color = AndroidGreen, trackColor = Color.White.copy(alpha = 0.15f))
        Spacer(Modifier.height(12.dp))
        Text("Driver: ${driver.ifEmpty { tr("System driver", "Driver sistem") }}", color = Color.White.copy(alpha = 0.6f),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * Driver switch animation, shown after the restart while the new driver loads.
 * [result] is null while loading. Success fades out right away; failure shows a message first.
 */
@Composable
fun DriverSwitchScreen(from: String, to: String, result: Boolean?, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    // Starts opaque so the home page never flashes after the restart.
    val appear = remember { Animatable(1f) }
    val done by rememberUpdatedState(onDone)
    val loaded by rememberUpdatedState(result)
    val context = LocalContext.current
    // Off: the whole story plays before fading out.
    val skip = remember { Config.prefs(context).getBoolean("skip_switch_anim", true) }
    BackHandler {}
    LaunchedEffect(Unit) {
        val story = launch { progress.animateTo(1f, tween(TOTAL_MS, easing = LinearEasing)) }
        if (skip) delay(MIN_VISIBLE_MS) else story.join()
        val ok = snapshotFlow { loaded }.filterNotNull().first()
        if (!ok) delay(2000)
        appear.animateTo(0f, tween(450))
        story.cancel()
        done()
    }
    FullScreen(Modifier.alpha(appear.value)) {
        EngineSwap({ progress.value }, Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1.5f).drawBehind {
            // Pulsing halo and rising particles behind the scene.
            val t = progress.value
            val pulse = 1f + 0.08f * kotlin.math.sin(t * 60f)
            drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(GreenMid.copy(alpha = 0.28f), GreenDeep.copy(alpha = 0.12f), Color.Transparent),
                radius = size.width * 0.6f * pulse), size.width * 0.6f * pulse)
            for (i in 0 until 14) {
                val rise = (t * (3f + i % 3) + i * 0.137f) % 1f
                drawCircle((if (i % 2 == 0) GreenLight else GreenDeep).copy(alpha = 0.7f * (1f - rise)),
                    (2 + i % 3).dp.toPx(), androidx.compose.ui.geometry.Offset(size.width * ((i * 0.618f) % 1f), size.height * (1f - rise)))
            }
        })
        Spacer(Modifier.height(28.dp))
        Text(tr("Swapping engine (driver)", "Mengganti mesin (driver)"), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        // The old name fades while the new one rises and lights up.
        Text(from.ifEmpty { tr("System driver", "Driver sistem") }, color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { alpha = 1f - 0.65f * progress.value })
        Icon(painterResource(R.drawable.ic_arrow_down), null, Modifier.padding(vertical = 4.dp).size(24.dp), tint = AndroidGreen)
        Text(to.ifEmpty { tr("System driver", "Driver sistem") }, color = AndroidGreen, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.graphicsLayer {
                alpha = 0.3f + 0.7f * progress.value
                translationY = (1f - progress.value) * 12.dp.toPx()
            })
        Spacer(Modifier.height(28.dp))
        androidx.compose.foundation.Canvas(Modifier.width(220.dp).height(6.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.15f), cornerRadius = r)
            drawRoundRect(AndroidGreen, size = size.copy(width = size.width * progress.value), cornerRadius = r)
        }
        Spacer(Modifier.height(12.dp))
        Text(when (result) {
            null -> tr("Loading driver...", "Memuat driver...")
            true -> tr("Driver ready", "Driver siap")
            false -> tr("Driver failed. See the System page.", "Driver gagal. Lihat halaman Sistem.")
        },
            color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Storyboard: 23 frames, each with its own length in milliseconds (edit to speed up / slow down).
//  1 Bugdroid idle behind the engine     2 bends down and presses the button   3 engine stops
//  4 holds the engine with both hands    5 stands up carrying it               6 turns left
//  7 walks left                          8 stops                               9 puts it on the old stock
// 10 stands up                          11 turns around                       12 walks right
// 13 arrives at the new stock           14 opens the new stock                15 takes the new engine
// 16 turns around                       17 walks to the middle                18 stops
// 19 faces the screen                   20 bends down                         21 sets the engine down
// 22 switches it on                     23 stands up
// "Left" and "right" are as seen on screen: Bugdroid's own right turn from the front view faces screen-left.
// ─────────────────────────────────────────────────────────────────────────────────────────────
private val FRAME_MS = intArrayOf(
    600, 500, 500, 450, 500, 500, 1100, 250, 650, 300, 650, 1800,
    250, 550, 600, 650, 1150, 250, 550, 400, 550, 750, 500
)
private val TOTAL_MS = FRAME_MS.sum()
/** Short floor so a fast load still reads as a transition instead of a flicker. */
private const val MIN_VISIBLE_MS = 900L
private val FRAME_T0 = FloatArray(FRAME_MS.size + 1).also { t ->
    var acc = 0
    for (i in FRAME_MS.indices) { t[i] = acc / TOTAL_MS.toFloat(); acc += FRAME_MS[i] }
    t[FRAME_MS.size] = 1f
}

/**
 * Bugdroid swaps the engine. The scene is 300 x 200 units; the old stock (a pallet) is on the left, the
 * new stock (a locker) on the right. Every pose value below is a sum of eased steps taken inside the
 * frame that owns it, so each of the 23 frames can be found by its `fr(n, ...)` calls.
 */
@Composable
private fun EngineSwap(progress: () -> Float, modifier: Modifier) {
    Canvas(modifier) {
        val p = progress()
        val u = size.width / 300f
        val tSec = p * TOTAL_MS / 1000f
        val shade = Color(0xFF1FA889)
        val outline = Color(0xFF0E7F74)
        val cyan = Color(0xFF5CE1E6)
        val red = Color(0xFFE5483D)

        fun at(x: Float, y: Float) = Offset(x * u, y * u)
        fun dim(w: Float, h: Float) = Size(w * u, h * u)
        fun box(c: Color, x: Float, y: Float, w: Float, h: Float, r: Float) =
            drawRoundRect(c, at(x, y), dim(w, h), CornerRadius(r * u))
        fun line(c: Color, x1: Float, y1: Float, x2: Float, y2: Float, w: Float) =
            drawLine(c, at(x1, y1), at(x2, y2), w * u, StrokeCap.Round)
        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
        fun frameStart(i: Int) = FRAME_T0[i - 1]
        /** Linear 0..1 progress inside the window [a, b] of frame i (fractions of that frame, may overrun). */
        fun win(i: Int, a: Float, b: Float): Float {
            val s = FRAME_T0[i - 1]
            val d = FRAME_T0[i] - s
            return ((p - (s + a * d)) / ((b - a) * d)).coerceIn(0f, 1f)
        }
        fun fr(i: Int, a: Float = 0f, b: Float = 1f): Float { val t = win(i, a, b); return t * t * (3f - 2f * t) }
        /** Walking speed profile: speed up, cruise, slow down. */
        fun walkS(t: Float): Float {
            val a = 0.2f
            val v = 1f / (1f - a)
            return when {
                t < a -> v * t * t / (2f * a)
                t < 1f - a -> v * (a / 2f + (t - a))
                else -> 1f - v * (1f - t) * (1f - t) / (2f * a)
            }
        }

        // ── Layout ──
        val floorY = 160f
        val midX = 150f
        val oldStockX = 48f
        val oldStockTop = 148f
        val newStockX = 256f
        val hold = 49f   // distance between Bugdroid and the engine it carries
        val es = 0.85f   // engine scale

        // ── Bugdroid timeline ──
        val x = midX - 53f * walkS(win(7, 0f, 1f)) + 110f * walkS(win(12, 0f, 1f)) - 57f * walkS(win(17, 0f, 1f))
        // face: -1 = screen-left, 0 = towards the screen, 1 = screen-right
        val face = -fr(6) + 2f * fr(11) - 2f * fr(16) + fr(19)
        val k = abs(face)
        val bend = fr(2, 0f, 0.55f) - fr(5, 0f, 0.9f) +
            0.6f * (fr(9, 0f, 0.4f) - fr(10, 0f, 0.8f)) +
            0.25f * (fr(14, 0f, 0.4f) - fr(14, 0.7f, 1f)) +
            0.35f * (fr(15, 0f, 0.4f) - fr(15, 0.4f, 1f)) +
            0.9f * (fr(20) - fr(23))
        val depth = 1f - fr(5, 0f, 0.9f) + fr(21, 0.2f, 1f)      // 1 = standing behind the engine
        val grip = fr(4, 0.2f, 0.9f) - fr(9, 0.55f, 0.85f) + fr(15, 0.15f, 0.4f) - fr(21, 0.45f, 0.8f)
        val press = fr(2, 0.45f, 0.85f) - fr(4, 0f, 0.35f) + fr(22, 0f, 0.4f) - fr(23, 0f, 0.35f)
        val push = fr(2, 0.78f, 0.88f) - fr(3, 0f, 0.2f) + fr(22, 0.45f, 0.55f) - fr(22, 0.6f, 0.75f)
        val doorReach = fr(14, 0f, 0.25f) - fr(14, 0.55f, 0.8f)
        val openT = fr(14, 0.2f, 0.85f)
        // Gait of the walk in progress: 0 = no walk. Each half cycle moves the body exactly one step.
        var dir = 0f
        var dist = 0f
        var total = 0f
        for ((frame, length) in listOf(7 to -53f, 12 to 110f, 17 to -57f)) {
            val t = win(frame, 0f, 1f)
            if (t > 0f && t < 1f) {
                dir = if (length < 0f) -1f else 1f
                total = abs(length)
                dist = total * walkS(t)
            }
        }
        val step = if (total > 0f) total / max(1, (total / 24f).roundToInt()) else 1f
        // Ease the feet out of and back into the standing pose.
        val amp = if (dir == 0f) 0f else min(1f, min(dist, total - dist) / step)
        val cycle = dist / (2f * step)
        /** Foot offset (x along the walk, y lift) for the leg on [side]. */
        fun foot(side: Float): Offset {
            val c = (cycle + if (side > 0f) 0.5f else 0f) % 1f
            if (c < 0.5f) return Offset((0.5f - 2f * c) * step * dir * amp, 0f) // planted
            val s = (c - 0.5f) * 2f
            return Offset((s - 0.5f) * step * dir * amp, sin(s * PI.toFloat()) * 7f * amp)
        }
        val walking = amp
        // Highest when the legs pass each other.
        val bounce = abs(sin(cycle * 2f * PI.toFloat())) * 2.6f * amp
        // A small hop with every turn so the feet do not look glued down.
        fun turnHop(i: Int) = sin(win(i, 0f, 1f) * PI.toFloat())
        val turning = turnHop(6) + turnHop(11) + turnHop(16) + turnHop(19)
        val breathe = sin(tSec * 3.2f) * 0.7f * (1f - walking)

        val gy = floorY - 9f * depth
        // A happy hop once the new engine is running.
        val cheer = win(22, 0.6f, 1.6f)
        val hop = 10f * sin(cheer.coerceIn(0f, 1f) * 3.14159f)
        val hipY = gy - 22f + 12f * bend - bounce - hop - 4f * turning + breathe
        val ty = hipY - 50f
        val cx = x   // head, body, arms and legs share one centre line in profile
        val halfW = 25f   // body is as wide as the head (50 units) from every angle
        val lean = 14f * bend * face
        val farSide = if (face >= 0f) 1f else -1f
        val nearSide = -farSide
        // Turning is a rotation around the vertical axis: face -1..1 maps to -90..90 degrees.
        val yaw = face * PI.toFloat() / 2f
        val cosYaw = cos(yaw)
        val sinYaw = sin(yaw)
        /** Screen x offset and depth (positive = towards the viewer) of a point at [angle] on a cylinder. */
        fun around(angle: Float, radius: Float) = Offset(radius * sin(angle + yaw), cos(angle + yaw))
        val rad = lean * 0.0174533f
        val cr = cos(rad)
        val sr = sin(rad)
        fun rotX(px: Float, py: Float) = cx + (px - cx) * cr - (py - hipY) * sr
        fun rotY(px: Float, py: Float) = hipY + (px - cx) * sr + (py - hipY) * cr

        // ── Engines ──
        val heldBy = 134f + 14f * bend
        val gripOld = p < frameStart(11)
        val lift = fr(5, 0.1f, 0.85f)
        val place = fr(9, 0.3f, 0.65f)
        val ox = lerp(lerp(midX, x + sinYaw * hold, lift), oldStockX, place)
        val oy = lerp(lerp(floorY, heldBy, lift), oldStockTop, place)
        val take = fr(15, 0.3f, 0.9f)
        val put = fr(21, 0.25f, 0.7f)
        val nx = lerp(lerp(newStockX, x + sinYaw * hold, take), midX, put)
        val ny = lerp(lerp(150f, heldBy, take), floorY, put)
        val runOld = 1f - fr(3, 0.1f, 0.4f)
        val tOffSec = (frameStart(3) + 0.4f * (FRAME_T0[3] - FRAME_T0[2])) * TOTAL_MS / 1000f
        val onStart = frameStart(22) + 0.55f * (FRAME_T0[22] - FRAME_T0[21])
        val newOn = p >= onStart
        val onGlow = win(22, 0.5f, 0.8f)
        val btn = if (gripOld) Offset(midX, floorY - 42f * es) else Offset(midX - 3f * es, floorY - 51f * es)
        val gex = if (gripOld) ox else nx
        val gey = if (gripOld) oy else ny
        val ghw = if (gripOld) 24f else 30f
        val ghy = if (gripOld) 24f else 19f
        val doorW = 66f * (1f - 0.88f * openT)
        val doorL = 288f - doorW

        fun oldEngine(ex: Float, ey: Float) {
            val metal = Color(0xFF8D949B)
            val dark = Color(0xFF4A5056)
            val amp = 3f * runOld
            val jx = 0.6f * runOld * sin(tSec * 90f)
            withTransform({ translate((ex + jx) * u, ey * u); scale(es, es, Offset.Zero) }) {
                for (side in listOf(-1f, 1f)) {
                    val pump = amp * sin(tSec * 55f + side * 1.6f)
                    line(dark, side * 5f, -20f, side * (20f + pump * 0.4f), -41f - pump, 17f)
                    for (n in 0..2) {
                        val px = side * (10f + n * 4f)
                        val py = -27f - n * 5.5f
                        line(metal, px - 7f, py + side * 5f, px + 7f, py - side * 5f, 2.5f)
                    }
                }
                drawCircle(dark, 18f * u, at(-4f, -19f))
                drawCircle(metal, 17f * u, at(0f, -17f))
                drawCircle(dark, 8f * u, at(0f, -17f))
                val a = 40f * min(tSec, tOffSec)
                line(metal, 0f, -17f, 7f * cos(a), -17f + 7f * sin(a), 3f)
                // power button on a post between the cylinders
                line(dark, 0f, -34f, 0f, -38f + 1.5f * push, 3f)
                drawCircle(red, 4.6f * u, at(0f, -42f + 2.5f * push))
                drawCircle(Color(0xFFFF9C94), 1.6f * u, at(-1.3f, -43.3f + 2.5f * push))
            }
        }

        fun newEngine(ex: Float, ey: Float, on: Boolean) {
            val c = if (on) Glow else Color(0xFF7FB7A4)
            val turn = if (on) (p - onStart) * TOTAL_MS / 1000f * 28f else 0.3f
            withTransform({ translate(ex * u, ey * u); scale(es, es, Offset.Zero) }) {
                if (on) drawCircle(Glow.copy(alpha = 0.15f * onGlow), 48f * u, at(0f, -24f))
                box(Color(0xFF0A2A22), -34f, -45f, 62f, 36f, 18f)
                box(Color(0xFF1E5C49), -29f, -40f, 62f, 36f, 18f)
                box(cyan, -16f, -40f, 5f, 36f, 2f)
                box(c, -6f, -27f, 16f, 10f, 5f)
                box(Color(0xFF39434A), -35f, -31f, 9f, 18f, 3f)
                val ix = 22f
                val iy = -22f
                drawCircle(Color(0xFFB8C4CC), 17f * u, at(ix, iy))
                drawCircle(Night, 13f * u, at(ix, iy))
                for (n in 0..5) {
                    val a = turn + n * 1.0472f
                    line(c, ix, iy, ix + 11f * cos(a), iy + 11f * sin(a), 3.5f)
                }
                drawCircle(Color.White, 3f * u, at(ix, iy))
                // power button on top: red while off, green once running
                box(Color(0xFF39434A), -10f, -49f, 14f, 5f, 2f)
                drawCircle(if (on) Glow else red, 4.3f * u, at(-3f, -51f + 2.5f * push))
            }
        }

        fun shadow(ex: Float, ey: Float, w: Float, fade: Float) = drawOval(
            Color.Black.copy(alpha = 0.3f * fade * (1f - ((floorY - ey) / 40f).coerceIn(0f, 1f))),
            at(ex - w / 2f, floorY - 2f), dim(w, 9f)
        )

        // ── Bugdroid's arms ──
        fun shoulder(side: Float): Offset {
            val lx = cx + side * (halfW + 8.5f) * cosYaw
            val ly = ty + 9f
            return Offset(rotX(lx, ly), rotY(lx, ly))
        }
        fun hand(side: Float, s: Offset): Offset {
            // Arms swing against the leg on the same side.
            val swing = -foot(side).x * 0.9f
            var hx = s.x + side * 3f * (1f - k) + swing
            var hy = s.y + 28f - abs(swing) * 0.18f - hop * 2.5f
            if (side == 1f) {   // the screen-right arm presses the power button
                hx = lerp(hx, btn.x, press)
                hy = lerp(hy, btn.y - 5f + 2.5f * push, press)
            }
            val gripX = lerp(gex + side * ghw, gex - face * (ghw - 6f) + side * 2f, k)
            hx = lerp(hx, gripX, grip)
            hy = lerp(hy, gey - ghy, grip)
            if (side == nearSide) {   // the near arm pulls the locker door
                hx = lerp(hx, doorL + 7f, doorReach)
                hy = lerp(hy, 100f, doorReach)
            }
            return Offset(hx, hy)
        }
        /** A limb in one flat colour; the far one is darker so the side view stays readable. */
        fun arm(side: Float, far: Boolean) {
            val s = shoulder(side)
            val h = hand(side, s)
            // In side view the near arm overlaps the body, so give it a darker rim.
            if (!far && k > 0.3f) line(shade.copy(alpha = k), s.x, s.y, h.x, h.y, 15f)
            line(if (far) shade else AndroidGreen, s.x, s.y, h.x, h.y, 12f)
        }

        fun leg(side: Float, far: Boolean) {
            val hipX = x + side * 10.5f * cosYaw
            val f = foot(side)
            val color = if (far) shade else AndroidGreen
            // The leg pivots at the hip and ends in a rounded foot.
            line(color, hipX, hipY - 6f, hipX + f.x, gy - 6.5f - f.y - hop - 4f * turning, 13f)
        }

        // ═════════ Draw ═════════
        line(Color.White.copy(alpha = 0.18f), 8f, 163f, 292f, 163f, 3f)
        shadow(ox, oy, 52f, 1f - place)
        shadow(nx, ny, 56f, take)
        drawOval(Color.Black.copy(alpha = 0.3f), at(x - 26f, gy - 2f), dim(52f, 9f))

        // Old stock: a worn pallet on the left
        box(Color(0xFF454C53), 10f, 148f, 76f, 6f, 2f)
        box(Color(0xFF5C646C), 10f, 148f, 76f, 1.6f, 1f)
        for (fx in listOf(14f, 43f, 72f)) box(Color(0xFF30363B), fx, 154f, 10f, 8f, 1.5f)

        // New stock: a locker on the right; the engine waits inside, behind the door
        box(Color(0xFF0A2A22), 218f, 90f, 74f, 72f, 5f)
        box(Color(0xFF031A14), 221f, 93f, 68f, 66f, 3f)
        if (openT > 0f) box(Glow.copy(alpha = 0.16f * openT), 221f, 93f, 68f, 66f, 3f)
        box(cyan, 228f, 87f, 54f, 3f, 1.5f)
        if (p < frameStart(15)) newEngine(nx, ny, false)
        box(Color(0xFF1E5C49), doorL, 94f, doorW, 64f, 3f)
        box(cyan, doorL, 94f, doorW, 3f, 1.5f)
        drawCircle(Color(0xFFB8C4CC), 3.2f * u, at(doorL + 7f, 100f))

        // Bugdroid
        if (k > 0.5f) arm(farSide, true)
        leg(farSide, k > 0.5f)
        leg(nearSide, false)
        withTransform({ rotate(lean, at(cx, hipY)) }) {
            // Body: flat shoulders, round bottom, lit from the upper left
            fun body(grow: Float) = Path().apply {
                val top = CornerRadius((3f + grow) * u)
                val bottom = CornerRadius((7f + grow) * u)
                addRoundRect(RoundRect((cx - halfW - grow) * u, (ty - grow) * u, (cx + halfW + grow) * u,
                    (ty + 50f + grow) * u, top, top, bottom, bottom))
            }
            drawPath(body(0f), AndroidGreen)

            val headY = ty - 4f + 3f * bend * (1f - k)
            val squash = 1f - 0.16f * bend * (1f - k)   // looking down
            withTransform({ scale(1f, squash, at(cx, headY)) }) {
                // Antennae and eyes sit on a round head, so they travel around it while turning.
                for (side in listOf(-1f, 1f)) {
                    // Mounted on the sides of the head: centred in profile, spread apart from the front.
                    val x1 = cx + side * 12f * cosYaw + side * 1.5f * k
                    val x2 = cx + side * 20f * cosYaw + side * 3.5f * k
                    val sway = foot(1f).y * 0.25f - foot(-1f).y * 0.25f
                    line(if (side == farSide && k > 0.5f) shade else AndroidGreen, x1, headY - 19f - 3f * k, x2 + sway, headY - 36f - 3f * k, 3f)
                }
                val hx = cx
                drawArc(AndroidGreen,
                    180f, 180f, true, at(hx - 25f, headY - 25f), dim(50f, 50f))
                // Eyes: one of them turns out of sight in profile; he blinks now and then
                val open = if (tSec % 2.7f in 1.3f..1.42f) 0.15f else 1f
                val eyeY = headY - 12f + 3f * bend * (1f - k)
                for (side in listOf(-1f, 1f)) {
                    val e = around(side * 0.48f, 23f)
                    if (e.y <= 0.05f) continue // rotated behind the head
                    val w = 5.4f * (0.45f + 0.55f * e.y)
                    drawOval(Color.White.copy(alpha = min(1f, e.y * 3f)), at(cx + e.x - w / 2f, eyeY - 2.7f * open),
                        dim(w, 5.4f * open))
                }
            }
        }

        // Engines are drawn in front of Bugdroid, so a carried or resting engine hides his legs
        oldEngine(ox, oy)
        val smoke = win(3, 0.35f, 2f)
        if (smoke > 0f && smoke < 1f) for (n in 0..2) {
            drawCircle(Color(0xFFB4BCC4).copy(alpha = 0.5f * (1f - smoke)), (3f + smoke * 6f + n) * u,
                at(ox + (n - 1) * 6f + sin(smoke * 7f + n) * 2f, oy - 46f * es - smoke * (16f + n * 5f)))
        }
        if (p >= frameStart(15)) newEngine(nx, ny, newOn)

        // Arms on top: they wrap around whatever is being held
        if (k <= 0.5f) arm(farSide, false)
        arm(nearSide, false)

        // Burst when the new engine fires up
        val ring = fr(22, 0.55f, 1.8f)
        if (ring > 0f && ring < 1f) drawCircle(Glow.copy(alpha = 1f - ring), (30f + 65f * ring) * u,
            at(midX, 135f), style = Stroke(4f * u))
    }
}
