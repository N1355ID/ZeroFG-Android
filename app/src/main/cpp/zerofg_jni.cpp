#include <jni.h>
#include "vkload.h"

#include <algorithm>
#include <cstdint>
#include <memory>
#include <sstream>
#include <string>
#include <vector>

#include "zerofg/zerofg.h"

namespace {

std::string VersionString(uint32_t version) {
    std::ostringstream out;
    out << VK_VERSION_MAJOR(version) << '.'
        << VK_VERSION_MINOR(version) << '.'
        << VK_VERSION_PATCH(version);
    return out.str();
}

const char* StatusString(zerofg::Status status) {
    switch (status) {
        case zerofg::Status::kSuccess: return "success";
        case zerofg::Status::kInvalidArgument: return "invalid argument";
        case zerofg::Status::kUnsupported: return "unsupported";
        case zerofg::Status::kOutOfMemory: return "out of memory";
        case zerofg::Status::kVulkanError: return "Vulkan error";
    }
    return "unknown";
}

std::string ProbeVulkan() {
    std::ostringstream report;
    report << "ZeroFG engine 1.3.0\n";

    if (!vkGetInstanceProcAddr || !vkCreateInstance) {
        report << TR("Failed to load driver", "Driver gagal dimuat") << "\nCORE_READY=false\n";
        return report.str();
    }
    uint32_t loaderVersion = VK_API_VERSION_1_0;
    if (vkEnumerateInstanceVersion != nullptr &&
        vkEnumerateInstanceVersion(&loaderVersion) != VK_SUCCESS) {
        loaderVersion = VK_API_VERSION_1_0;
    }
    report << "Vulkan loader: " << VersionString(loaderVersion) << "\n";

    VkApplicationInfo appInfo{};
    appInfo.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    appInfo.pApplicationName = "ZeroFG";
    appInfo.applicationVersion = VK_MAKE_VERSION(0, 1, 0);
    appInfo.pEngineName = "ZeroFG Android Host";
    appInfo.engineVersion = VK_MAKE_VERSION(1, 0, 0);
    appInfo.apiVersion = loaderVersion < VK_API_VERSION_1_1 ? VK_API_VERSION_1_0 : VK_API_VERSION_1_3;

    VkInstanceCreateInfo instanceInfo{};
    instanceInfo.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    instanceInfo.pApplicationInfo = &appInfo;

    VkInstance instance = VK_NULL_HANDLE;
    VkResult result = vkCreateInstance(&instanceInfo, nullptr, &instance);
    if (result != VK_SUCCESS || instance == VK_NULL_HANDLE) {
        report << "Vulkan instance: unavailable (VkResult " << result << ")\n";
        report << "CORE_READY=false\n";
        return report.str();
    }

    vkLoadInstance(instance);

    uint32_t physicalCount = 0;
    result = vkEnumeratePhysicalDevices(instance, &physicalCount, nullptr);
    if (result != VK_SUCCESS || physicalCount == 0) {
        report << "GPU: " << TR("not found", "tidak ditemukan") << "\n";
        report << "CORE_READY=false\n";
        vkDestroyInstance(instance, nullptr);
        return report.str();
    }

    std::vector<VkPhysicalDevice> devices(physicalCount);
    result = vkEnumeratePhysicalDevices(instance, &physicalCount, devices.data());
    if (result != VK_SUCCESS) {
        report << "GPU: " << TR("could not be read", "gagal dibaca") << "\n";
        report << "CORE_READY=false\n";
        vkDestroyInstance(instance, nullptr);
        return report.str();
    }

    VkPhysicalDevice selected = VK_NULL_HANDLE;
    VkPhysicalDeviceProperties selectedProperties{};
    for (VkPhysicalDevice device : devices) {
        VkPhysicalDeviceProperties properties{};
        vkGetPhysicalDeviceProperties(device, &properties);
        if (selected == VK_NULL_HANDLE || properties.apiVersion > selectedProperties.apiVersion) {
            selected = device;
            selectedProperties = properties;
        }
    }

    report << "GPU: " << selectedProperties.deviceName << "\n";
    report << TR("Device Vulkan API: ", "Vulkan API perangkat: ") << VersionString(selectedProperties.apiVersion) << "\n";

    if (selectedProperties.apiVersion >= VK_API_VERSION_1_2 && vkGetPhysicalDeviceProperties2) {
        VkPhysicalDeviceDriverProperties driver{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES};
        VkPhysicalDeviceProperties2 p2{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, &driver};
        vkGetPhysicalDeviceProperties2(selected, &p2);
        report << TR("Active driver: ", "Driver aktif: ") << driver.driverName << " " << driver.driverInfo << "\n";
    }

    if (selectedProperties.apiVersion < VK_API_VERSION_1_3) {
        report << TR("ZeroFG requires Vulkan 1.3 or newer", "Persyaratan ZeroFG: Vulkan 1.3 atau lebih baru") << "\n";
        report << "CORE_READY=false\n";
        vkDestroyInstance(instance, nullptr);
        return report.str();
    }

    VkPhysicalDeviceVulkan13Features supported13{};
    supported13.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES;
    VkPhysicalDeviceFeatures2 supported{};
    supported.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2;
    supported.pNext = &supported13;
    vkGetPhysicalDeviceFeatures2(selected, &supported);

    const bool sync2Supported = supported13.synchronization2 == VK_TRUE;
    const bool extendedFormatsSupported =
        supported.features.shaderStorageImageExtendedFormats == VK_TRUE;
    report << "synchronization2: " << (sync2Supported ? TR("available", "tersedia") : TR("not available", "tidak tersedia")) << "\n";
    report << "shaderStorageImageExtendedFormats: "
           << (extendedFormatsSupported ? TR("available", "tersedia") : TR("not available", "tidak tersedia")) << "\n";

    if (!sync2Supported || !extendedFormatsSupported) {
        report << "CORE_READY=false\n";
        vkDestroyInstance(instance, nullptr);
        return report.str();
    }

    uint32_t queueFamilyCount = 0;
    vkGetPhysicalDeviceQueueFamilyProperties(selected, &queueFamilyCount, nullptr);
    std::vector<VkQueueFamilyProperties> queueFamilies(queueFamilyCount);
    vkGetPhysicalDeviceQueueFamilyProperties(selected, &queueFamilyCount, queueFamilies.data());

    uint32_t computeFamily = UINT32_MAX;
    for (uint32_t i = 0; i < queueFamilyCount; ++i) {
        if ((queueFamilies[i].queueFlags & VK_QUEUE_COMPUTE_BIT) != 0 &&
            queueFamilies[i].queueCount > 0) {
            computeFamily = i;
            break;
        }
    }
    if (computeFamily == UINT32_MAX) {
        report << TR("Compute queue: not available", "Queue compute: tidak tersedia") << "\nCORE_READY=false\n";
        vkDestroyInstance(instance, nullptr);
        return report.str();
    }

    const float queuePriority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{};
    queueInfo.sType = VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO;
    queueInfo.queueFamilyIndex = computeFamily;
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &queuePriority;

    VkPhysicalDeviceVulkan13Features enabled13{};
    enabled13.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES;
    enabled13.synchronization2 = VK_TRUE;

    VkPhysicalDeviceFeatures enabledFeatures{};
    enabledFeatures.shaderStorageImageExtendedFormats = VK_TRUE;

    VkDeviceCreateInfo deviceInfo{};
    deviceInfo.sType = VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO;
    deviceInfo.pNext = &enabled13;
    deviceInfo.queueCreateInfoCount = 1;
    deviceInfo.pQueueCreateInfos = &queueInfo;
    deviceInfo.pEnabledFeatures = &enabledFeatures;

    VkDevice device = VK_NULL_HANDLE;
    result = vkCreateDevice(selected, &deviceInfo, nullptr, &device);
    if (result != VK_SUCCESS || device == VK_NULL_HANDLE) {
        report << "Vulkan logical device: " << TR("failed", "gagal") << " (VkResult " << result << ")\n";
        report << "CORE_READY=false\n";
        vkDestroyInstance(instance, nullptr);
        return report.str();
    }

    zerofg::CreateInfo createInfo{};
    createInfo.vulkan.instance = instance;
    createInfo.vulkan.physical_device = selected;
    createInfo.vulkan.device = device;
    createInfo.vulkan.get_instance_proc_addr = vkGetInstanceProcAddr;
    createInfo.mode = zerofg::Mode::kReallyZero;
    createInfo.backend = zerofg::Backend::kAuto;
    createInfo.frame_context_count = 3;
    createInfo.capabilities.effective_api_version = VK_API_VERSION_1_3;
    createInfo.capabilities.synchronization2_enabled = true;
    createInfo.capabilities.shader_storage_image_extended_formats_enabled = true;

    zerofg::Status engineStatus = zerofg::Status::kVulkanError;
    std::unique_ptr<zerofg::Interpolator> engine =
        zerofg::Interpolator::Create(createInfo, &engineStatus);

    if (engine != nullptr) {
        report << "ZeroFG::Interpolator::Create: " << TR("success", "berhasil") << "\n";
        report << "CORE_READY=true\n";
    } else {
        report << "ZeroFG::Interpolator::Create: " << StatusString(engineStatus) << "\n";
        report << "CORE_READY=false\n";
    }

    engine.reset();
    vkDestroyDevice(device, nullptr);
    vkDestroyInstance(instance, nullptr);
    return report.str();
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_zerofg_app_NativeZeroFg_probe(JNIEnv* env, jobject /* thiz */) {
    const std::string report = ProbeVulkan();
    return env->NewStringUTF(report.c_str());
}
