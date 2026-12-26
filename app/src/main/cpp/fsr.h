// FSR 1 passes: EASU (upscale) followed by RCAS (sharpen). One GPU job at a time, so sets can be rewritten.
#pragma once
#include <cmath>
#include <cstring>
#include "vkload.h"
#include "easu.spv.h"
#include "rcas.spv.h"

struct Fsr {
  VkSampler sampler{}; VkDescriptorSetLayout sets{}; VkPipelineLayout layout{}; VkDescriptorPool pool{};
  VkPipeline easu{}, rcas{}; VkDescriptorSet easuSet{}, rcasSet{};

  bool pipeline(VkDevice dev, const uint32_t* code, size_t size, VkPipeline* out) {
    VkShaderModuleCreateInfo m{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO}; m.codeSize = size; m.pCode = code;
    VkShaderModule module{};
    if (vkCreateShaderModule(dev, &m, nullptr, &module) != VK_SUCCESS) return false;
    VkComputePipelineCreateInfo c{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
    c.stage = {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO, nullptr, 0, VK_SHADER_STAGE_COMPUTE_BIT, module, "main", nullptr};
    c.layout = layout;
    const VkResult r = vkCreateComputePipelines(dev, VK_NULL_HANDLE, 1, &c, nullptr, out);
    vkDestroyShaderModule(dev, module, nullptr);
    return r == VK_SUCCESS;
  }
  bool init(VkDevice dev) {
    VkSamplerCreateInfo s{VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO};
    s.magFilter = s.minFilter = VK_FILTER_LINEAR;
    s.addressModeU = s.addressModeV = s.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    if (vkCreateSampler(dev, &s, nullptr, &sampler) != VK_SUCCESS) return false;
    VkDescriptorSetLayoutBinding b[2] = {
        {0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1, VK_SHADER_STAGE_COMPUTE_BIT, nullptr},
        {1, VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, 1, VK_SHADER_STAGE_COMPUTE_BIT, nullptr}};
    VkDescriptorSetLayoutCreateInfo d{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO}; d.bindingCount = 2; d.pBindings = b;
    if (vkCreateDescriptorSetLayout(dev, &d, nullptr, &sets) != VK_SUCCESS) return false;
    VkPushConstantRange range{VK_SHADER_STAGE_COMPUTE_BIT, 0, 64};
    VkPipelineLayoutCreateInfo l{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
    l.setLayoutCount = 1; l.pSetLayouts = &sets; l.pushConstantRangeCount = 1; l.pPushConstantRanges = &range;
    if (vkCreatePipelineLayout(dev, &l, nullptr, &layout) != VK_SUCCESS) return false;
    VkDescriptorPoolSize sizes[2] = {{VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 2}, {VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, 2}};
    VkDescriptorPoolCreateInfo p{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO}; p.maxSets = 2; p.poolSizeCount = 2; p.pPoolSizes = sizes;
    if (vkCreateDescriptorPool(dev, &p, nullptr, &pool) != VK_SUCCESS) return false;
    VkDescriptorSetLayout two[2] = {sets, sets}; VkDescriptorSet result[2];
    VkDescriptorSetAllocateInfo a{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
    a.descriptorPool = pool; a.descriptorSetCount = 2; a.pSetLayouts = two;
    if (vkAllocateDescriptorSets(dev, &a, result) != VK_SUCCESS) return false;
    easuSet = result[0]; rcasSet = result[1];
    return pipeline(dev, kEasu, sizeof(kEasu), &easu) && pipeline(dev, kRcas, sizeof(kRcas), &rcas);
  }
  void bind(VkDevice dev, VkDescriptorSet set, VkImageView in, VkImageView out) {
    VkDescriptorImageInfo i{sampler, in, VK_IMAGE_LAYOUT_GENERAL}, o{VK_NULL_HANDLE, out, VK_IMAGE_LAYOUT_GENERAL};
    VkWriteDescriptorSet w[2]{};
    for (uint32_t n = 0; n < 2; n++) {
      w[n].sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET; w[n].dstSet = set; w[n].dstBinding = n; w[n].descriptorCount = 1;
    }
    w[0].descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER; w[0].pImageInfo = &i;
    w[1].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_IMAGE; w[1].pImageInfo = &o;
    vkUpdateDescriptorSets(dev, 2, w, 0, nullptr);
  }
  void dispatch(VkCommandBuffer cb, VkPipeline p, VkDescriptorSet set, const uint32_t* con, VkExtent2D out) {
    vkCmdBindPipeline(cb, VK_PIPELINE_BIND_POINT_COMPUTE, p);
    vkCmdBindDescriptorSets(cb, VK_PIPELINE_BIND_POINT_COMPUTE, layout, 0, 1, &set, 0, nullptr);
    vkCmdPushConstants(cb, layout, VK_SHADER_STAGE_COMPUTE_BIT, 0, 64, con);
    vkCmdDispatch(cb, (out.width + 7) / 8, (out.height + 7) / 8, 1);
  }
  // Same values as FsrEasuCon() from ffx_fsr1.h.
  void upscale(VkCommandBuffer cb, uint32_t w, uint32_t h, VkExtent2D out) {
    const float rx = float(w) / out.width, ry = float(h) / out.height, x = 1.f / w, y = 1.f / h;
    const float f[16] = {rx, ry, .5f * rx - .5f, .5f * ry - .5f, x, y, x, -y, -x, 2 * y, x, 2 * y, 0, 4 * y, 0, 0};
    uint32_t con[16]; std::memcpy(con, f, sizeof(con));
    dispatch(cb, easu, easuSet, con, out);
  }
  // stops: 0 = sharpest, larger = softer.
  void sharpen(VkCommandBuffer cb, float stops, VkExtent2D out) {
    const float s = std::exp2(-stops);
    uint32_t con[16]{}; std::memcpy(con, &s, 4);
    dispatch(cb, rcas, rcasSet, con, out);
  }
  void destroy(VkDevice dev) {
    if (easu) vkDestroyPipeline(dev, easu, nullptr);
    if (rcas) vkDestroyPipeline(dev, rcas, nullptr);
    if (pool) vkDestroyDescriptorPool(dev, pool, nullptr);
    if (layout) vkDestroyPipelineLayout(dev, layout, nullptr);
    if (sets) vkDestroyDescriptorSetLayout(dev, sets, nullptr);
    if (sampler) vkDestroySampler(dev, sampler, nullptr);
  }
};
