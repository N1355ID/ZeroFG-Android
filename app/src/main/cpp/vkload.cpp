#define VK_USE_PLATFORM_ANDROID_KHR
#include "vkload.h"

#include <adrenotools/driver.h>
#include <dlfcn.h>
#include <jni.h>
#include <cstdlib>
#include <string>

bool gIndonesian = false;
extern "C" JNIEXPORT void JNICALL Java_com_zerofg_app_NativeZeroFg_setIndonesian(JNIEnv*, jobject, jboolean value) {
  gIndonesian = value;
}

static void* gLib = nullptr;

void vkLoadInstance(VkInstance i) {
#define VK_LOAD(n) n = reinterpret_cast<PFN_##n>(vkGetInstanceProcAddr(i, #n));
  VK_FUNCS(VK_LOAD)
  VK_LOAD(vkCreateAndroidSurfaceKHR)
}

// One driver per process. Switching drivers restarts the app.
extern "C" JNIEXPORT jboolean JNICALL Java_com_zerofg_app_NativeZeroFg_setDriver(
    JNIEnv* env, jobject, jstring hookDir, jstring driverDir, jstring library) {
  if (gLib) return JNI_TRUE;
  auto str = [env](jstring s) {
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string r(c);
    env->ReleaseStringUTFChars(s, c);
    return r;
  };
  const std::string hook = str(hookDir), dir = str(driverDir), name = str(library);
    // Some PanVK builds hide old Mali (v6/v7) without this variable.
    if (!name.empty()) setenv("PAN_I_WANT_A_BROKEN_VULKAN_DRIVER", "1", 1);
  gLib = name.empty() ? dlopen("libvulkan.so", RTLD_NOW)
                      : adrenotools_open_libvulkan(RTLD_NOW, ADRENOTOOLS_DRIVER_CUSTOM, nullptr,
                            hook.c_str(), dir.c_str(), name.c_str(), nullptr, nullptr);
  if (!gLib) return JNI_FALSE;
  vkGetInstanceProcAddr = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(gLib, "vkGetInstanceProcAddr"));
  if (!vkGetInstanceProcAddr) return JNI_FALSE;
#define VK_GLOBAL(n) n = reinterpret_cast<PFN_##n>(vkGetInstanceProcAddr(VK_NULL_HANDLE, #n));
  VK_GLOBALS(VK_GLOBAL)
  return JNI_TRUE;
}
