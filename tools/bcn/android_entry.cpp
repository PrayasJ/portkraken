// The names Wine's display driver looks a layer up by. It asks for the functions that need no instance too,
// which a layer is never asked for by Android's own loader: those go to the system's driver.
#include <cstring>
#include <dlfcn.h>
#include <vulkan/vulkan.h>

extern "C" {
VkResult VKAPI_CALL BCnLayer_CreateInstance(const VkInstanceCreateInfo *, const VkAllocationCallbacks *, VkInstance *);
PFN_vkVoidFunction VKAPI_CALL BCnLayer_GetInstanceProcAddr(VkInstance, const char *);
PFN_vkVoidFunction VKAPI_CALL BCnLayer_GetDeviceProcAddr(VkDevice, const char *);

__attribute__((visibility("default"))) PFN_vkVoidFunction VKAPI_CALL vkGetInstanceProcAddr(VkInstance instance, const char *name)
{
    if (!instance && std::strcmp(name, "vkCreateInstance")) {
        static void *system = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
        static auto next = system ? reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(system, "vkGetInstanceProcAddr")) : nullptr;
        return next ? next(nullptr, name) : nullptr;
    }
    return BCnLayer_GetInstanceProcAddr(instance, name);
}

__attribute__((visibility("default"))) PFN_vkVoidFunction VKAPI_CALL vkGetDeviceProcAddr(VkDevice device, const char *name)
{
    return BCnLayer_GetDeviceProcAddr(device, name);
}
}
