package com.zerofg;
import android.hardware.HardwareBuffer;
interface ICapture {
    @nullable HardwareBuffer capture(int uid, int w, int h) = 1;
    void destroy() = 16777114;
}
