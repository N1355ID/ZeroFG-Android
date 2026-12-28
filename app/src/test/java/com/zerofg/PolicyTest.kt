package com.zerofg
import org.junit.Assert.*
import org.junit.Test
class PolicyTest {
    @Test fun policy() {
        assertTrue(shouldInterpolate(33.3f, 60f, 0))
        assertFalse(shouldInterpolate(16.6f, 60f, 0))
        assertFalse(shouldInterpolate(33.3f, 60f, 3))
    }
    @Test fun pacing() {
        assertEquals(17L, realDelayMs(33.3f, 10f, 60f))   // relaxed: half the interval
        assertEquals(17L, realDelayMs(45f, 40f, 60f))     // tight: one vsync
        assertEquals(25L, realDelayMs(50f, 12f, 60f))
    }
    @Test fun capture() {
        assertNull(captureIssue(CaptureMethod.SHIZUKU, true, 31))
        assertNotNull(captureIssue(CaptureMethod.SHIZUKU, true, 34))
        assertNotNull(captureIssue(CaptureMethod.PROJECTION, true, 31))
        assertNull(captureIssue(CaptureMethod.PROJECTION, false, 31))
        assertNull(captureIssue(CaptureMethod.PROJECTION, true, 34))
        assertNull(captureIssue(CaptureMethod.PROJECTION, true, 31, skipCapture = true))
        assertNotNull(captureIssue(CaptureMethod.PROJECTION, true, 30, skipCapture = true))
    }
    @Test fun size() {
        assertEquals(252 to 560, workSize(720, 1600, 0.35f))
        assertEquals(240 to 532, workSize(720, 1600, 0.3f))
        assertEquals(378 to 840, workSize(1080, 2400, 0.35f))
        assertEquals(360 to 800, workSize(720, 1600, 0.5f))
    }
    @Test fun multiplier() {
        assertEquals(1, midCount(33.3f, 60f, 4))
        assertEquals(2, midCount(50f, 60f, 3))
        assertEquals(3, midCount(66.7f, 60f, 4))
        assertEquals(3, midCount(33.3f, 60f, 4, true))
        assertEquals(30, sourceFps(30, 60f, 4))
        assertEquals(20, sourceFps(30, 60f, 3, true))
        assertEquals(15, sourceFps(30, 60f, 4, true))
        assertEquals(60, sourceFps(60, 120f, 4))
        assertEquals(72, sourceFps(72, 144f, 2))
        assertEquals(4, midCount(33.3f, 144f, 5))
        assertEquals(3, autoMultiplier(90f, 30))
        assertEquals(5, autoMultiplier(144f, 30))
        assertEquals(30, sourceFps(30, 90f, 3))
        assertEquals(17L, realDelayMs(66.7f, 20f, 60f, 4))
        assertEquals(15, midCount(200f, 120f, 16))
        assertEquals(5, sourceFps(5, 120f, 2))
        assertEquals(120, sourceFps(240, 120f, 2))
        assertEquals(240, sourceFps(240, 120f, UNLIMITED))
        assertEquals(120, sourceFps(NO_FPS_LIMIT, 120f, 2))
        assertTrue(shouldInterpolate(200f, 60f, 0))
    }
}
