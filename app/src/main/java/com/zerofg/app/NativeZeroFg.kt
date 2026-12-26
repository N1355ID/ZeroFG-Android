package com.zerofg.app

/** JNI bridge to the Vulkan capability probe and the upstream ZeroFG 1.3 core. */
object NativeZeroFg {
    init {
        System.loadLibrary("zfghost")
    }

    external fun setDriver(hookDir: String, driverDir: String, library: String): Boolean
    external fun probe(): String
    external fun setIndonesian(value: Boolean)
}
