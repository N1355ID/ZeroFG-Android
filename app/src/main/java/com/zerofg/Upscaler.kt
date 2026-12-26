package com.zerofg

/** Read by the engine whenever the native host is (re)built. width x height is the full output size. */
object Upscaler {
    @Volatile var fsr = false
    @Volatile var width = 0
    @Volatile var height = 0
}
