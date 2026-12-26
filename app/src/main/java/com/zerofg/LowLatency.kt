package com.zerofg

/** Present frames as soon as possible instead of spacing them evenly. Set from the overlay panel. */
object LowLatency {
    @Volatile var on = true
    /** Fresher input at the cost of GPU: one mid frame at most, and one extra Shizuku capture worker. */
    @Volatile var ultra = false
}
