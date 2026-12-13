package dev.rfilm.client.projection;

import dev.rfilm.Rfilm;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkApplicationInfo;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkComputePipelineCreateInfo;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkDeviceCreateInfo;
import org.lwjgl.vulkan.VkDeviceQueueCreateInfo;
import org.lwjgl.vulkan.VkFenceCreateInfo;
import org.lwjgl.vulkan.VkInstance;
import org.lwjgl.vulkan.VkInstanceCreateInfo;
import org.lwjgl.vulkan.VkMemoryAllocateInfo;
import org.lwjgl.vulkan.VkMemoryBarrier;
import org.lwjgl.vulkan.VkMemoryRequirements;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkQueueFamilyProperties;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;
import org.lwjgl.vulkan.VkSubmitInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.concurrent.CompletableFuture;

/// It uses its own small Vulkan instance and device (compute queue only) rather than the game's, so it never shares a queue with the renderer and runs entirely on the projection worker
/// thread: every method of this class runs there.
final class VkProjectionRaycaster implements ProjectionRaycaster {
    private static final long FENCE_TIMEOUT_NANOS = 5_000_000_000L;

    private final VkInstance instance;
    private final VkPhysicalDevice physicalDevice;
    private final VkDevice device;
    private final VkQueue queue;
    private final String deviceName;
    private long shaderModule;
    private long setLayout;
    private long pipelineLayout;
    private long pipeline;
    private long descriptorPool;
    private long descriptorSet;
    private long commandPool;
    private VkCommandBuffer commandBuffer;
    private long fence;
    private final long[] buffers = new long[ProjectionShader.BINDINGS];
    private final long[] memories = new long[ProjectionShader.BINDINGS];
    private final long[] mapped = new long[ProjectionShader.BINDINGS];
    private final long[] sizes = new long[ProjectionShader.BINDINGS];
    private boolean descriptorsStale = true;

    private VkProjectionRaycaster(VkInstance instance, VkPhysicalDevice physicalDevice, VkDevice device, VkQueue queue, int queueFamily,
        String deviceName) {
        this.instance = instance;
        this.physicalDevice = physicalDevice;
        this.device = device;
        this.queue = queue;
        this.deviceName = deviceName;
        try {
            createPipeline();
            commandBuffer = createCommands(queueFamily);
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    @Override
    public String name() {
        return "Vulkan compute (" + deviceName + ")";
    }

    private static void check(int result, String call) {
        if (result != VK10.VK_SUCCESS) {
            throw new IllegalStateException(call + " failed: " + result);
        }
    }

    /// Worker thread only.
    static VkProjectionRaycaster create() {
        try {
            VK.getFunctionProvider();
        } catch (IllegalStateException notLoaded) {
            VK.create();
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkApplicationInfo app = VkApplicationInfo.calloc(stack).sType$Default()
                .pApplicationName(stack.UTF8("rfilm projection")).apiVersion(VK10.VK_MAKE_API_VERSION(0, 1, 1, 0));
            VkInstanceCreateInfo instanceInfo = VkInstanceCreateInfo.calloc(stack).sType$Default().pApplicationInfo(app);
            PointerBuffer pointer = stack.mallocPointer(1);
            check(VK10.vkCreateInstance(instanceInfo, null, pointer), "vkCreateInstance");
            VkInstance instance = new VkInstance(pointer.get(0), instanceInfo);
            try {
                IntBuffer count = stack.mallocInt(1);
                check(VK10.vkEnumeratePhysicalDevices(instance, count, null), "vkEnumeratePhysicalDevices");
                PointerBuffer devices = stack.mallocPointer(count.get(0));
                check(VK10.vkEnumeratePhysicalDevices(instance, count, devices), "vkEnumeratePhysicalDevices");

                VkPhysicalDevice best = null;
                int bestFamily = -1;
                int bestRank = -1;
                String bestName = "";
                for (int i = 0; i < devices.capacity(); i++) {
                    VkPhysicalDevice candidate = new VkPhysicalDevice(devices.get(i), instance);
                    int family = computeFamily(candidate, stack);
                    if (family < 0) {
                        continue;
                    }
                    VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.calloc(stack);
                    VK10.vkGetPhysicalDeviceProperties(candidate, properties);
                    int rank = switch (properties.deviceType()) {
                        case VK10.VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU -> 3;
                        case VK10.VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU -> 2;
                        case VK10.VK_PHYSICAL_DEVICE_TYPE_CPU -> 0;
                        default -> 1;
                    };
                    if (rank > bestRank) {
                        best = candidate;
                        bestFamily = family;
                        bestRank = rank;
                        bestName = properties.deviceNameString();
                    }
                }
                if (best == null) {
                    throw new IllegalStateException("no Vulkan device with a compute queue");
                }

                VkDeviceQueueCreateInfo.Buffer queueInfo = VkDeviceQueueCreateInfo.calloc(1, stack).sType$Default()
                    .queueFamilyIndex(bestFamily).pQueuePriorities(stack.floats(1.0F));
                VkDeviceCreateInfo deviceInfo = VkDeviceCreateInfo.calloc(stack).sType$Default().pQueueCreateInfos(queueInfo);
                check(VK10.vkCreateDevice(best, deviceInfo, null, pointer), "vkCreateDevice");
                VkDevice device = new VkDevice(pointer.get(0), best, deviceInfo);
                VK10.vkGetDeviceQueue(device, bestFamily, 0, pointer);
                VkQueue queue = new VkQueue(pointer.get(0), device);
                return new VkProjectionRaycaster(instance, best, device, queue, bestFamily, bestName);
            } catch (RuntimeException e) {
                VK10.vkDestroyInstance(instance, null);
                throw e;
            }
        }
    }

    private static int computeFamily(VkPhysicalDevice device, MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        VK10.vkGetPhysicalDeviceQueueFamilyProperties(device, count, null);
        VkQueueFamilyProperties.Buffer families = VkQueueFamilyProperties.calloc(count.get(0), stack);
        VK10.vkGetPhysicalDeviceQueueFamilyProperties(device, count, families);
        for (int i = 0; i < families.capacity(); i++) {
            if ((families.get(i).queueFlags() & VK10.VK_QUEUE_COMPUTE_BIT) != 0) {
                return i;
            }
        }
        return -1;
    }

    private static ByteBuffer compileSpirv(String source) {
        long compiler = Shaderc.shaderc_compiler_initialize();
        long options = Shaderc.shaderc_compile_options_initialize();
        long result = 0;
        try {
            Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_1);
            Shaderc.shaderc_compile_options_set_optimization_level(options, Shaderc.shaderc_optimization_level_performance);
            result = Shaderc.shaderc_compile_into_spv(compiler, source, Shaderc.shaderc_compute_shader, "projection.comp", "main", options);
            if (result == 0) {
                throw new IllegalStateException("shaderc returned no result");
            }
            if (Shaderc.shaderc_result_get_compilation_status(result) != Shaderc.shaderc_compilation_status_success) {
                throw new IllegalStateException("Projection shader did not compile: " + Shaderc.shaderc_result_get_error_message(result));
            }
            ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
            if (bytes == null) {
                throw new IllegalStateException("shaderc returned no bytecode");
            }
            ByteBuffer copy = MemoryUtil.memAlloc(bytes.remaining());
            copy.put(bytes).flip();
            return copy;
        } finally {
            if (result != 0) {
                Shaderc.shaderc_result_release(result);
            }
            Shaderc.shaderc_compile_options_release(options);
            Shaderc.shaderc_compiler_release(compiler);
        }
    }

    private void createPipeline() {
        ByteBuffer spirv = compileSpirv(ProjectionShader.source("450"));
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer handle = stack.mallocLong(1);
            check(VK10.vkCreateShaderModule(device, VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(spirv), null, handle),
                "vkCreateShaderModule");
            shaderModule = handle.get(0);

            VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(ProjectionShader.BINDINGS, stack);
            for (int i = 0; i < ProjectionShader.BINDINGS; i++) {
                bindings.get(i).binding(i).descriptorType(VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(1)
                    .stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT);
            }
            check(VK10.vkCreateDescriptorSetLayout(device, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(bindings),
                null, handle), "vkCreateDescriptorSetLayout");
            setLayout = handle.get(0);

            check(VK10.vkCreatePipelineLayout(device, VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(setLayout)),
                null, handle), "vkCreatePipelineLayout");
            pipelineLayout = handle.get(0);

            VkPipelineShaderStageCreateInfo stage = VkPipelineShaderStageCreateInfo.calloc(stack).sType$Default()
                .stage(VK10.VK_SHADER_STAGE_COMPUTE_BIT).module(shaderModule).pName(stack.UTF8("main"));
            VkComputePipelineCreateInfo.Buffer pipelineInfo = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default()
                .stage(stage).layout(pipelineLayout);
            check(VK10.vkCreateComputePipelines(device, VK10.VK_NULL_HANDLE, pipelineInfo, null, handle), "vkCreateComputePipelines");
            pipeline = handle.get(0);

            VkDescriptorPoolSize.Buffer poolSizes = VkDescriptorPoolSize.calloc(1, stack)
                .type(VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(ProjectionShader.BINDINGS);
            check(VK10.vkCreateDescriptorPool(device, VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(1).pPoolSizes(poolSizes),
                null, handle), "vkCreateDescriptorPool");
            descriptorPool = handle.get(0);

            check(VK10.vkAllocateDescriptorSets(device, VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                .descriptorPool(descriptorPool).pSetLayouts(stack.longs(setLayout)), handle), "vkAllocateDescriptorSets");
            descriptorSet = handle.get(0);
        } finally {
            MemoryUtil.memFree(spirv);
        }
    }

    private VkCommandBuffer createCommands(int queueFamily) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer handle = stack.mallocLong(1);
            check(VK10.vkCreateCommandPool(device, VkCommandPoolCreateInfo.calloc(stack).sType$Default()
                .flags(VK10.VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT).queueFamilyIndex(queueFamily), null, handle), "vkCreateCommandPool");
            commandPool = handle.get(0);
            PointerBuffer pointer = stack.mallocPointer(1);
            check(VK10.vkAllocateCommandBuffers(device, VkCommandBufferAllocateInfo.calloc(stack).sType$Default().commandPool(commandPool)
                .level(VK10.VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1), pointer), "vkAllocateCommandBuffers");
            VkCommandBuffer buffer = new VkCommandBuffer(pointer.get(0), device);
            check(VK10.vkCreateFence(device, VkFenceCreateInfo.calloc(stack).sType$Default(), null, handle), "vkCreateFence");
            fence = handle.get(0);
            return buffer;
        }
    }

    private void ensureBuffer(int i, long size) {
        size = Math.max(16, size);
        if (buffers[i] != VK10.VK_NULL_HANDLE && sizes[i] >= size) {
            return;
        }
        destroyBuffer(i);
        size = Math.max(size, sizes[i] * 2);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer handle = stack.mallocLong(1);
            check(VK10.vkCreateBuffer(device, VkBufferCreateInfo.calloc(stack).sType$Default().size(size)
                .usage(VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT).sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE), null, handle), "vkCreateBuffer");
            buffers[i] = handle.get(0);
            VkMemoryRequirements requirements = VkMemoryRequirements.calloc(stack);
            VK10.vkGetBufferMemoryRequirements(device, buffers[i], requirements);
            int type = memoryType(requirements.memoryTypeBits(), VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK10.VK_MEMORY_PROPERTY_HOST_COHERENT_BIT, stack);
            check(VK10.vkAllocateMemory(device, VkMemoryAllocateInfo.calloc(stack).sType$Default().allocationSize(requirements.size())
                .memoryTypeIndex(type), null, handle), "vkAllocateMemory");
            memories[i] = handle.get(0);
            check(VK10.vkBindBufferMemory(device, buffers[i], memories[i], 0), "vkBindBufferMemory");
            PointerBuffer pointer = stack.mallocPointer(1);
            check(VK10.vkMapMemory(device, memories[i], 0, VK10.VK_WHOLE_SIZE, 0, pointer), "vkMapMemory");
            mapped[i] = pointer.get(0);
            sizes[i] = size;
            descriptorsStale = true;
        }
    }

    private int memoryType(int allowed, int flags, MemoryStack stack) {
        VkPhysicalDeviceMemoryProperties properties = VkPhysicalDeviceMemoryProperties.calloc(stack);
        VK10.vkGetPhysicalDeviceMemoryProperties(physicalDevice, properties);
        for (int i = 0; i < properties.memoryTypeCount(); i++) {
            if ((allowed & (1 << i)) != 0 && (properties.memoryTypes(i).propertyFlags() & flags) == flags) {
                return i;
            }
        }
        throw new IllegalStateException("no host visible memory for storage buffers");
    }

    private void destroyBuffer(int i) {
        if (buffers[i] != VK10.VK_NULL_HANDLE) {
            VK10.vkDestroyBuffer(device, buffers[i], null);
        }
        if (memories[i] != VK10.VK_NULL_HANDLE) {
            VK10.vkFreeMemory(device, memories[i], null);
        }
        buffers[i] = VK10.VK_NULL_HANDLE;
        memories[i] = VK10.VK_NULL_HANDLE;
        mapped[i] = 0;
    }

    private void updateDescriptors() {
        if (!descriptorsStale) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(ProjectionShader.BINDINGS, stack);
            for (int i = 0; i < ProjectionShader.BINDINGS; i++) {
                VkDescriptorBufferInfo.Buffer info = VkDescriptorBufferInfo.calloc(1, stack).buffer(buffers[i]).offset(0).range(VK10.VK_WHOLE_SIZE);
                writes.get(i).sType$Default().dstSet(descriptorSet).dstBinding(i).descriptorType(VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER)
                    .pBufferInfo(info).descriptorCount(1);
            }
            VK10.vkUpdateDescriptorSets(device, writes, null);
        }
        descriptorsStale = false;
    }

    /// Worker thread only.
    RaycastResult run(RaycastJob job) {
        int faceCount = job.faces().length;
        if (faceCount == 0) {
            return new RaycastResult(new int[0], new float[0]);
        }
        int uvFloats = faceCount * ProjectionMath.UV_PER_FACE * 2;
        ensureBuffer(0, (long) job.occupancy().length * Integer.BYTES);
        ensureBuffer(1, (long) faceCount * Integer.BYTES);
        ensureBuffer(2, 16);
        ensureBuffer(3, (long) faceCount * Integer.BYTES);
        ensureBuffer(4, (long) uvFloats * Float.BYTES);
        updateDescriptors();

        MemoryUtil.memIntBuffer(mapped[0], job.occupancy().length).put(job.occupancy());
        MemoryUtil.memIntBuffer(mapped[1], faceCount).put(job.faces());
        MemoryUtil.memPutFloat(mapped[2], job.tanX());
        MemoryUtil.memPutFloat(mapped[2] + 4, job.tanY());
        MemoryUtil.memPutInt(mapped[2] + 8, faceCount);
        MemoryUtil.memPutInt(mapped[2] + 12, 0);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            check(VK10.vkResetCommandBuffer(commandBuffer, 0), "vkResetCommandBuffer");
            check(VK10.vkBeginCommandBuffer(commandBuffer, VkCommandBufferBeginInfo.calloc(stack).sType$Default()
                .flags(VK10.VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)), "vkBeginCommandBuffer");
            VK10.vkCmdBindPipeline(commandBuffer, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
            VK10.vkCmdBindDescriptorSets(commandBuffer, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, pipelineLayout, 0, stack.longs(descriptorSet), null);
            VK10.vkCmdDispatch(commandBuffer, (faceCount + ProjectionShader.LOCAL_SIZE - 1) / ProjectionShader.LOCAL_SIZE, 1, 1);
            VkMemoryBarrier.Buffer toHost = VkMemoryBarrier.calloc(1, stack).sType$Default()
                .srcAccessMask(VK10.VK_ACCESS_SHADER_WRITE_BIT).dstAccessMask(VK10.VK_ACCESS_HOST_READ_BIT);
            VK10.vkCmdPipelineBarrier(commandBuffer, VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK10.VK_PIPELINE_STAGE_HOST_BIT, 0, toHost, null, null);
            check(VK10.vkEndCommandBuffer(commandBuffer), "vkEndCommandBuffer");

            check(VK10.vkResetFences(device, fence), "vkResetFences");
            VkSubmitInfo submit = VkSubmitInfo.calloc(stack).sType$Default().pCommandBuffers(stack.pointers(commandBuffer));
            check(VK10.vkQueueSubmit(queue, submit, fence), "vkQueueSubmit");
            check(VK10.vkWaitForFences(device, fence, true, FENCE_TIMEOUT_NANOS), "vkWaitForFences");
        }

        int[] masks = new int[faceCount];
        float[] uvs = new float[uvFloats];
        MemoryUtil.memIntBuffer(mapped[3], faceCount).get(masks);
        MemoryUtil.memFloatBuffer(mapped[4], uvFloats).get(uvs);
        return new RaycastResult(masks, uvs);
    }

    @Override
    public Pending submit(RaycastJob job) {
        CompletableFuture<RaycastResult> future = CompletableFuture.supplyAsync(() -> run(job), ProjectionCompute.WORKER);
        return () -> future.isDone() ? future.join() : null;
    }

    @Override
    public void close() {
        CompletableFuture.runAsync(this::destroy, ProjectionCompute.WORKER).exceptionally(e -> {
            Rfilm.LOGGER.warn("Could not release the projection Vulkan device", e);
            return null;
        });
    }

    private void destroy() {
        VK10.vkDeviceWaitIdle(device);
        for (int i = 0; i < buffers.length; i++) {
            destroyBuffer(i);
        }
        if (fence != VK10.VK_NULL_HANDLE) {
            VK10.vkDestroyFence(device, fence, null);
        }
        if (commandPool != VK10.VK_NULL_HANDLE) {
            VK10.vkDestroyCommandPool(device, commandPool, null);
        }
        if (descriptorPool != VK10.VK_NULL_HANDLE) {
            VK10.vkDestroyDescriptorPool(device, descriptorPool, null);
        }
        if (pipeline != VK10.VK_NULL_HANDLE) {
            VK10.vkDestroyPipeline(device, pipeline, null);
        }
        if (pipelineLayout != VK10.VK_NULL_HANDLE) {
            VK10.vkDestroyPipelineLayout(device, pipelineLayout, null);
        }
        if (setLayout != VK10.VK_NULL_HANDLE) {
            VK10.vkDestroyDescriptorSetLayout(device, setLayout, null);
        }
        if (shaderModule != VK10.VK_NULL_HANDLE) {
            VK10.vkDestroyShaderModule(device, shaderModule, null);
        }
        VK10.vkDestroyDevice(device, null);
        VK10.vkDestroyInstance(instance, null);
    }
}
