package com.zerofg

/** Live values for adaptive framegen; refreshed by the service once per second. */
object Tuning {
    /** 0 = adaptive off, -1 = screen refresh rate, otherwise the target output FPS. */
    @Volatile var target = 0
    @Volatile var sourceFps = 0f
}
