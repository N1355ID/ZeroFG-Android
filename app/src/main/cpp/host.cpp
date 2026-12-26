#define VK_USE_PLATFORM_ANDROID_KHR
#include <android/hardware_buffer_jni.h>
#include <android/native_window_jni.h>
#include <jni.h>
#include "vkload.h"
#include <cstdlib>
#include <string>
#include <vector>
#include "zerofg/zerofg.h"
#include "fsr.h"
static std::string gError;
#define VK(x) do { VkResult r_ = (x); if (r_ < 0) { gError = std::string(#x).substr(0, std::string(#x).find('(')) + " = " + std::to_string(r_); return false; } } while (0)

struct Img { VkImage i{}; VkDeviceMemory m{}; VkImageView v{}; };

struct Host {
  ANativeWindow* win{}; VkInstance inst{}; VkPhysicalDevice gpu{}; VkDevice dev{}; VkQueue q{};
  VkSurfaceKHR surf{}; VkSwapchainKHR sc{}; VkExtent2D ext{}; std::vector<VkImage> sw;
  std::vector<VkSemaphore> done; VkSemaphore acq{}; VkFence fence{}; VkCommandPool pool{}; VkCommandBuffer cb{};
  Img frame[2], out; uint32_t w{}, h{}; int cur = 0; bool light = false, unlimited = false; uint64_t seq = 0;
  std::unique_ptr<zerofg::Interpolator> fg;
  // FSR 1: outW x outH is the screen size; up = EASU result, sharp = RCAS result.
  Fsr fsr; bool useFsr = false; uint32_t outW = 0, outH = 0; Img up, sharp;

  bool makeOutputImage(Img& g) {
    const uint32_t keepW = w, keepH = h; w = ext.width; h = ext.height;  // makeImage uses w x h
    const bool ok = makeImage(g, VK_FORMAT_R8G8B8A8_UNORM,
        VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
    w = keepW; h = keepH;
    return ok;
  }

  uint32_t memType(uint32_t bits) {
    VkPhysicalDeviceMemoryProperties p; vkGetPhysicalDeviceMemoryProperties(gpu, &p);
    for (uint32_t n = 0; n < p.memoryTypeCount; n++) if (bits & (1u << n)) return n;
    return 0;
  }
  bool makeImage(Img& g, VkFormat f, VkImageUsageFlags use, AHardwareBuffer* ahb = nullptr) {
    VkExternalMemoryImageCreateInfo ex{VK_STRUCTURE_TYPE_EXTERNAL_MEMORY_IMAGE_CREATE_INFO};
    ex.handleTypes = VK_EXTERNAL_MEMORY_HANDLE_TYPE_ANDROID_HARDWARE_BUFFER_BIT_ANDROID;
    VkImageCreateInfo ci{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
    ci.pNext = ahb ? &ex : nullptr; ci.imageType = VK_IMAGE_TYPE_2D; ci.format = f; ci.extent = {w, h, 1};
    ci.mipLevels = ci.arrayLayers = 1; ci.samples = VK_SAMPLE_COUNT_1_BIT; ci.usage = use;
    VK(vkCreateImage(dev, &ci, nullptr, &g.i));
    VkMemoryAllocateInfo ai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
    VkImportAndroidHardwareBufferInfoANDROID im{VK_STRUCTURE_TYPE_IMPORT_ANDROID_HARDWARE_BUFFER_INFO_ANDROID};
    VkMemoryDedicatedAllocateInfo de{VK_STRUCTURE_TYPE_MEMORY_DEDICATED_ALLOCATE_INFO};
    if (ahb) {
      auto get = (PFN_vkGetAndroidHardwareBufferPropertiesANDROID)
          vkGetDeviceProcAddr(dev, "vkGetAndroidHardwareBufferPropertiesANDROID");
      VkAndroidHardwareBufferPropertiesANDROID pr{VK_STRUCTURE_TYPE_ANDROID_HARDWARE_BUFFER_PROPERTIES_ANDROID};
      VK(get(dev, ahb, &pr));
      im.buffer = ahb; de.pNext = &im; de.image = g.i; ai.pNext = &de;
      ai.allocationSize = pr.allocationSize; ai.memoryTypeIndex = memType(pr.memoryTypeBits);
    } else {
      VkMemoryRequirements r; vkGetImageMemoryRequirements(dev, g.i, &r);
      ai.allocationSize = r.size; ai.memoryTypeIndex = memType(r.memoryTypeBits);
    }
    VK(vkAllocateMemory(dev, &ai, nullptr, &g.m));
    VK(vkBindImageMemory(dev, g.i, g.m, 0));
    if (ahb) return true;
    VkImageViewCreateInfo vi{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
    vi.image = g.i; vi.viewType = VK_IMAGE_VIEW_TYPE_2D; vi.format = f;
    vi.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    VK(vkCreateImageView(dev, &vi, nullptr, &g.v));
    return true;
  }
  void drop(Img& g) {
    if (g.v) vkDestroyImageView(dev, g.v, nullptr);
    if (g.i) vkDestroyImage(dev, g.i, nullptr);
    if (g.m) vkFreeMemory(dev, g.m, nullptr);
    g = {};
  }
  void barrier(VkImage i, VkImageLayout from, VkImageLayout to,
               uint32_t srcQ = VK_QUEUE_FAMILY_IGNORED, uint32_t dstQ = VK_QUEUE_FAMILY_IGNORED) {
    VkImageMemoryBarrier b{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
    b.srcAccessMask = VK_ACCESS_MEMORY_WRITE_BIT;
    b.dstAccessMask = VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT;
    b.oldLayout = from; b.newLayout = to; b.srcQueueFamilyIndex = srcQ; b.dstQueueFamilyIndex = dstQ;
    b.image = i; b.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    vkCmdPipelineBarrier(cb, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,
                         0, 0, nullptr, 0, nullptr, 1, &b);
  }
  uint32_t family = 0;

  bool init(uint32_t width, uint32_t height) {
    w = width; h = height;
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO}; app.apiVersion = VK_API_VERSION_1_3;
    const char* ie[] = {"VK_KHR_surface", "VK_KHR_android_surface"};
    VkInstanceCreateInfo ic{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    ic.pApplicationInfo = &app; ic.enabledExtensionCount = 2; ic.ppEnabledExtensionNames = ie;
    if (!vkCreateInstance) { gError = TR("Vulkan driver not loaded", "driver Vulkan belum dimuat"); return false; }
    VK(vkCreateInstance(&ic, nullptr, &inst));
    vkLoadInstance(inst);
    uint32_t n = 1; VK(vkEnumeratePhysicalDevices(inst, &n, &gpu));
    if (!n) return false;
    VkPhysicalDeviceProperties pp; vkGetPhysicalDeviceProperties(gpu, &pp);
    if (pp.apiVersion < VK_API_VERSION_1_3) {
      gError = std::string(TR("driver only supports Vulkan ", "driver hanya Vulkan ")) + std::to_string(VK_VERSION_MAJOR(pp.apiVersion)) + "." +
          std::to_string(VK_VERSION_MINOR(pp.apiVersion)) + TR(", engine needs 1.3", ", engine butuh 1.3");
      return false;
    }
    VkQueueFamilyProperties qf[8]; uint32_t nq = 8; vkGetPhysicalDeviceQueueFamilyProperties(gpu, &nq, qf);
    const VkQueueFlags need = VK_QUEUE_GRAPHICS_BIT | VK_QUEUE_COMPUTE_BIT;
    while (family < nq && (qf[family].queueFlags & need) != need) family++;
    if (family == nq) { gError = TR("no graphics+compute queue", "queue graphics+compute tidak ada"); return false; }
    float prio = 1;
    VkDeviceQueueCreateInfo qc{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    qc.queueFamilyIndex = family; qc.queueCount = 1; qc.pQueuePriorities = &prio;
    const char* de[] = {"VK_KHR_swapchain", "VK_ANDROID_external_memory_android_hardware_buffer",
                        "VK_EXT_queue_family_foreign"};
    VkPhysicalDeviceVulkan13Features f13{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES};
    f13.synchronization2 = VK_TRUE;
    VkPhysicalDeviceFeatures ft{}; ft.shaderStorageImageExtendedFormats = VK_TRUE;
    VkDeviceCreateInfo dc{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    dc.pNext = &f13; dc.queueCreateInfoCount = 1; dc.pQueueCreateInfos = &qc;
    dc.enabledExtensionCount = 3; dc.ppEnabledExtensionNames = de; dc.pEnabledFeatures = &ft;
    VK(vkCreateDevice(gpu, &dc, nullptr, &dev));
    vkGetDeviceQueue(dev, family, 0, &q);

    VkAndroidSurfaceCreateInfoKHR sf{VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR}; sf.window = win;
    VK(vkCreateAndroidSurfaceKHR(inst, &sf, nullptr, &surf));
    VkSurfaceCapabilitiesKHR cap; VK(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(gpu, surf, &cap));
    // Swapchain matches the processing size; Android upscales. Much cheaper than a full-screen blit.
    ext = VkExtent2D{w, h};
    if (useFsr) {  // the swapchain is full size and FSR does the scaling instead of Android
      const VkExtent2D max = cap.maxImageExtent;
      ext.width = outW > w ? (outW < max.width ? outW : max.width) : w;
      ext.height = outH > h ? (outH < max.height ? outH : max.height) : h;
    }
    VkSwapchainCreateInfoKHR s{VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR};
    s.surface = surf; s.minImageCount = cap.minImageCount > 2 ? cap.minImageCount : 2;  // shortest present queue, lower latency
    if (cap.maxImageCount && s.minImageCount > cap.maxImageCount) s.minImageCount = cap.maxImageCount;
    s.imageFormat = VK_FORMAT_R8G8B8A8_UNORM; s.imageExtent = ext; s.imageArrayLayers = 1;
    s.imageUsage = VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    s.preTransform = (cap.supportedTransforms & VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR)
        ? VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR : cap.currentTransform;
    s.compositeAlpha = (cap.supportedCompositeAlpha & VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR)
        ? VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR : VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
    s.presentMode = VK_PRESENT_MODE_FIFO_KHR;
    // Max mode: MAILBOX never blocks on the screen refresh; frames the screen cannot show are replaced.
    if (unlimited) {
      VkPresentModeKHR modes[8]; uint32_t nm = 8;
      if (vkGetPhysicalDeviceSurfacePresentModesKHR(gpu, surf, &nm, modes) >= 0)
        for (uint32_t i = 0; i < nm; i++)
          if (modes[i] == VK_PRESENT_MODE_MAILBOX_KHR) {
            s.presentMode = modes[i];
            if (s.minImageCount < 3 && (!cap.maxImageCount || cap.maxImageCount >= 3)) s.minImageCount = 3;
          }
    } s.clipped = VK_TRUE;
    VK(vkCreateSwapchainKHR(dev, &s, nullptr, &sc));
    VK(vkGetSwapchainImagesKHR(dev, sc, &n, nullptr)); sw.resize(n); done.resize(n);
    VK(vkGetSwapchainImagesKHR(dev, sc, &n, sw.data()));
    VkSemaphoreCreateInfo se{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
    VK(vkCreateSemaphore(dev, &se, nullptr, &acq));
    for (auto& d : done) VK(vkCreateSemaphore(dev, &se, nullptr, &d));
    VkFenceCreateInfo fc{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO}; VK(vkCreateFence(dev, &fc, nullptr, &fence));
    VkCommandPoolCreateInfo pc{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
    pc.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT; pc.queueFamilyIndex = family;
    VK(vkCreateCommandPool(dev, &pc, nullptr, &pool));
    VkCommandBufferAllocateInfo ca{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
    ca.commandPool = pool; ca.commandBufferCount = 1; VK(vkAllocateCommandBuffers(dev, &ca, &cb));

    const VkImageUsageFlags in = VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT |
                                 VK_IMAGE_USAGE_TRANSFER_SRC_BIT;
    for (auto& g : frame) if (!makeImage(g, VK_FORMAT_R8G8B8A8_UNORM, in)) return false;
    if (!makeImage(out, VK_FORMAT_A2B10G10R10_UNORM_PACK32, VK_IMAGE_USAGE_STORAGE_BIT |
        VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT)) return false;

    if (useFsr && !(makeOutputImage(up) && makeOutputImage(sharp) && fsr.init(dev))) {
      gError = TR("FSR 1 failed to start on this GPU", "FSR 1 gagal dijalankan di GPU ini"); return false;
    }
    if (useFsr) fsr.bind(dev, fsr.rcasSet, up.v, sharp.v);
    zerofg::CreateInfo info;
    if (light) info.mode = zerofg::Mode::kReallyZero;  // economy engine
    info.vulkan.instance = inst; info.vulkan.physical_device = gpu; info.vulkan.device = dev;
    info.vulkan.get_instance_proc_addr = vkGetInstanceProcAddr;
    info.backend = zerofg::Backend::kCompat; info.frame_context_count = 8;  // reused in turn: every phase is waited for before the next
    info.capabilities.effective_api_version = VK_API_VERSION_1_3;
    info.capabilities.synchronization2_enabled = true;
    info.capabilities.shader_storage_image_extended_formats_enabled = true;
    zerofg::Status st; fg = zerofg::Interpolator::Create(info, &st);
    if (!fg || fg->Resize(w, h, VK_FORMAT_R8G8B8A8_UNORM, VK_FORMAT_A2B10G10R10_UNORM_PACK32)
        != zerofg::Status::kSuccess) { gError = TR("the ZeroFG engine rejected this driver", "engine ZeroFG menolak driver ini"); return false; }
    if (!begin()) return false;
    for (VkImage i : {frame[0].i, frame[1].i, out.i}) barrier(i, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_GENERAL);
    if (useFsr) for (VkImage i : {up.i, sharp.i}) barrier(i, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_GENERAL);
    return submit();
  }
  bool begin() {
    VkCommandBufferBeginInfo b{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    return vkBeginCommandBuffer(cb, &b) == VK_SUCCESS;
  }
  // One GPU job at a time: simple, with no queue build-up.
  bool submit(VkSemaphore wait = VK_NULL_HANDLE, VkSemaphore signal = VK_NULL_HANDLE) {
    VK(vkEndCommandBuffer(cb));
    VkPipelineStageFlags stage = VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
    VkSubmitInfo s{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    s.waitSemaphoreCount = wait ? 1 : 0; s.pWaitSemaphores = &wait; s.pWaitDstStageMask = &stage;
    s.commandBufferCount = 1; s.pCommandBuffers = &cb;
    s.signalSemaphoreCount = signal ? 1 : 0; s.pSignalSemaphores = &signal;
    VK(vkQueueSubmit(q, 1, &s, fence));
    VK(vkWaitForFences(dev, 1, &fence, VK_TRUE, 1000000000));
    return vkResetFences(dev, 1, &fence) == VK_SUCCESS;
  }
  bool show(const Img& source) {
    uint32_t n; VkResult a = vkAcquireNextImageKHR(dev, sc, 100000000, acq, VK_NULL_HANDLE, &n);
    if (a != VK_SUCCESS && a != VK_SUBOPTIMAL_KHR) return false;
    if (!begin()) return false;
    VkImage src = source.i; VkExtent2D size{w, h};
    if (useFsr) {
      fsr.bind(dev, fsr.easuSet, source.v, up.v);
      fsr.upscale(cb, w, h, ext);
      barrier(up.i, VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_GENERAL);
      fsr.sharpen(cb, 0.2f, ext);
      barrier(sharp.i, VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_GENERAL);
      src = sharp.i; size = ext;
    }
    barrier(sw[n], VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
    VkImageBlit r{};
    r.srcSubresource = r.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    r.srcOffsets[1] = {(int)size.width, (int)size.height, 1}; r.dstOffsets[1] = {(int)ext.width, (int)ext.height, 1};
    vkCmdBlitImage(cb, src, VK_IMAGE_LAYOUT_GENERAL, sw[n], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                   1, &r, VK_FILTER_LINEAR);
    barrier(sw[n], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);
    if (!submit(acq, done[n])) return false;
    VkPresentInfoKHR p{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
    p.waitSemaphoreCount = 1; p.pWaitSemaphores = &done[n];
    p.swapchainCount = 1; p.pSwapchains = &sc; p.pImageIndices = &n;
    VK(vkQueuePresentKHR(q, &p));
    return true;
  }
  zerofg::Image wrap(const Img& g, VkFormat f, VkImageUsageFlags use, uint64_t s) {
    zerofg::Image z; z.image = g.i; z.view = g.v; z.layout = VK_IMAGE_LAYOUT_GENERAL;
    z.format = f; z.width = w; z.height = h; z.usage = use; z.sequence = s;
    return z;
  }
  // Record one phase between two real frames. Later phases of the pair are much cheaper.
  bool record(int k, int count) {
    const VkImageUsageFlags in = VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT |
                                 VK_IMAGE_USAGE_TRANSFER_SRC_BIT;
    bool ok = fg->Interpolate(cb, (k - 1) % 8, wrap(frame[cur ^ 1], VK_FORMAT_R8G8B8A8_UNORM, in, seq - 1),
        wrap(frame[cur], VK_FORMAT_R8G8B8A8_UNORM, in, seq), float(k) / float(count + 1),
        wrap(out, VK_FORMAT_A2B10G10R10_UNORM_PACK32, VK_IMAGE_USAGE_STORAGE_BIT |
             VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT, 0)) == zerofg::Status::kSuccess;
    barrier(out.i, VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_GENERAL);
    return ok;
  }
  // count = mid frames (0..63). 1 = first mid shown, 0 = real frame shown, -1 = failed.
  int push(AHardwareBuffer* ahb, int count) {
    AHardwareBuffer_Desc d; AHardwareBuffer_describe(ahb, &d);
    Img src;
    if (!makeImage(src, VK_FORMAT_R8G8B8A8_UNORM, VK_IMAGE_USAGE_TRANSFER_SRC_BIT, ahb) || !begin()) {
      drop(src); return -1;
    }
    cur ^= 1; seq++;
    barrier(src.i, VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_GENERAL, VK_QUEUE_FAMILY_FOREIGN_EXT, family);
    VkImageCopy c{};
    c.srcSubresource = c.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    c.extent = {d.width < w ? d.width : w, d.height < h ? d.height : h, 1};
    vkCmdCopyImage(cb, src.i, VK_IMAGE_LAYOUT_GENERAL, frame[cur].i, VK_IMAGE_LAYOUT_GENERAL, 1, &c);
    barrier(frame[cur].i, VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_GENERAL);
    const bool mid = count > 0 && seq > 1 && record(1, count);
    bool ok = submit();
    drop(src);
    if (!ok || !show(mid ? out : frame[cur])) return -1;
    return mid ? 1 : 0;
  }
  // The k-th mid frame (2..count) of the last pair.
  bool next(int k, int count) {
    return seq > 1 && begin() && record(k, count) && submit() && show(out);
  }
  ~Host() {
    if (dev) {
      vkDeviceWaitIdle(dev); fg.reset();
      for (auto& g : frame) drop(g);
      drop(out); drop(up); drop(sharp);
      fsr.destroy(dev);
      if (pool) vkDestroyCommandPool(dev, pool, nullptr);
      if (fence) vkDestroyFence(dev, fence, nullptr);
      if (acq) vkDestroySemaphore(dev, acq, nullptr);
      for (auto d : done) if (d) vkDestroySemaphore(dev, d, nullptr);
      if (sc) vkDestroySwapchainKHR(dev, sc, nullptr);
      vkDestroyDevice(dev, nullptr);
    }
    if (surf) vkDestroySurfaceKHR(inst, surf, nullptr);
    if (inst) vkDestroyInstance(inst, nullptr);
    if (win) ANativeWindow_release(win);
  }
};

#define JNI(ret, name) extern "C" JNIEXPORT ret JNICALL Java_com_zerofg_Native_##name
JNI(jlong, create)(JNIEnv* e, jobject, jobject surface, jint w, jint h, jboolean light, jboolean turbo, jboolean unlimited,
    jboolean fsr, jint outW, jint outH) {
  gError.clear();
  // Read by the engine on Resize (see patch_engine.cmake).
  if (turbo) setenv("ZFG_TURBO", "1", 1); else unsetenv("ZFG_TURBO");
  auto* host = new Host;
  host->light = light;
  host->unlimited = unlimited;
  host->useFsr = fsr; host->outW = outW; host->outH = outH;
  host->win = ANativeWindow_fromSurface(e, surface);
  if (!host->init(w, h)) { delete host; return 0; }
  return reinterpret_cast<jlong>(host);
}
JNI(jstring, lastError)(JNIEnv* e, jobject) { return e->NewStringUTF(gError.c_str()); }
JNI(jint, push)(JNIEnv* e, jobject, jlong p, jobject hb, jint count) {
  return reinterpret_cast<Host*>(p)->push(AHardwareBuffer_fromHardwareBuffer(e, hb), count);
}
JNI(jboolean, next)(JNIEnv*, jobject, jlong p, jint k, jint count) {
  return reinterpret_cast<Host*>(p)->next(k, count);
}
JNI(jboolean, showReal)(JNIEnv*, jobject, jlong p) {
  auto* h = reinterpret_cast<Host*>(p);
  return h->show(h->frame[h->cur]);
}
JNI(void, destroy)(JNIEnv*, jobject, jlong p) { delete reinterpret_cast<Host*>(p); }
