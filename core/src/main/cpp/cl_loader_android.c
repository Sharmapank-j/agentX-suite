#define CL_TARGET_OPENCL_VERSION 200
#define CL_USE_DEPRECATED_OPENCL_1_2_APIS
#include <CL/cl.h>
#include <dlfcn.h>
#include <pthread.h>
#include <stddef.h>

static pthread_once_t g_cl_once = PTHREAD_ONCE_INIT;
static void * g_opencl_handle = NULL;

static void init_opencl_lib(void) {
    static const char * const candidates[] = {
        "libOpenCL.so",
        "/vendor/lib64/libOpenCL.so",
        "/system/vendor/lib64/libOpenCL.so"
    };
    for (size_t i = 0; i < sizeof(candidates) / sizeof(candidates[0]); ++i) {
        g_opencl_handle = dlopen(candidates[i], RTLD_NOW | RTLD_LOCAL);
        if (g_opencl_handle != NULL) {
            break;
        }
    }
}

static void * resolve_cl(const char * name) {
    pthread_once(&g_cl_once, init_opencl_lib);
    if (g_opencl_handle == NULL) {
        return NULL;
    }
    return dlsym(g_opencl_handle, name);
}

#define RESOLVE_PTR(fn_name, ret_type, args_sig, fallback_val, call_args) \
    typedef ret_type (*pfn_##fn_name) args_sig; \
    static pfn_##fn_name pfn = NULL; \
    if (pfn == NULL) { pfn = (pfn_##fn_name) resolve_cl(#fn_name); } \
    if (pfn == NULL) { return fallback_val; } \
    return pfn call_args;

#define RESOLVE_PTR_ERR(fn_name, ret_type, args_sig, errcode_ptr, call_args) \
    typedef ret_type (*pfn_##fn_name) args_sig; \
    static pfn_##fn_name pfn = NULL; \
    if (pfn == NULL) { pfn = (pfn_##fn_name) resolve_cl(#fn_name); } \
    if (pfn == NULL) { if (errcode_ptr) { *(errcode_ptr) = CL_INVALID_OPERATION; } return NULL; } \
    return pfn call_args;

CL_API_ENTRY cl_int CL_API_CALL clGetPlatformIDs(
        cl_uint num_entries, cl_platform_id * platforms, cl_uint * num_platforms) {
    pthread_once(&g_cl_once, init_opencl_lib);
    if (g_opencl_handle == NULL) {
        if (num_platforms != NULL) *num_platforms = 0;
        return -1001; /* CL_PLATFORM_NOT_FOUND_KHR */
    }
    RESOLVE_PTR(clGetPlatformIDs, cl_int,
        (cl_uint, cl_platform_id *, cl_uint *),
        -1001, (num_entries, platforms, num_platforms));
}

CL_API_ENTRY cl_int CL_API_CALL clGetPlatformInfo(
        cl_platform_id platform, cl_platform_info param_name,
        size_t param_value_size, void * param_value, size_t * param_value_size_ret) {
    RESOLVE_PTR(clGetPlatformInfo, cl_int,
        (cl_platform_id, cl_platform_info, size_t, void *, size_t *),
        CL_INVALID_PLATFORM, (platform, param_name, param_value_size, param_value, param_value_size_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clGetDeviceIDs(
        cl_platform_id platform, cl_device_type device_type,
        cl_uint num_entries, cl_device_id * devices, cl_uint * num_devices) {
    RESOLVE_PTR(clGetDeviceIDs, cl_int,
        (cl_platform_id, cl_device_type, cl_uint, cl_device_id *, cl_uint *),
        CL_DEVICE_NOT_FOUND, (platform, device_type, num_entries, devices, num_devices));
}

CL_API_ENTRY cl_int CL_API_CALL clGetDeviceInfo(
        cl_device_id device, cl_device_info param_name,
        size_t param_value_size, void * param_value, size_t * param_value_size_ret) {
    RESOLVE_PTR(clGetDeviceInfo, cl_int,
        (cl_device_id, cl_device_info, size_t, void *, size_t *),
        CL_INVALID_DEVICE, (device, param_name, param_value_size, param_value, param_value_size_ret));
}

CL_API_ENTRY cl_context CL_API_CALL clCreateContext(
        const cl_context_properties * properties, cl_uint num_devices, const cl_device_id * devices,
        void (CL_CALLBACK * pfn_notify)(const char *, const void *, size_t, void *),
        void * user_data, cl_int * errcode_ret) {
    typedef cl_context (*pfn_t)(const cl_context_properties *, cl_uint, const cl_device_id *,
        void (CL_CALLBACK *)(const char *, const void *, size_t, void *), void *, cl_int *);
    static pfn_t pfn = NULL;
    if (pfn == NULL) pfn = (pfn_t) resolve_cl("clCreateContext");
    if (pfn == NULL) { if (errcode_ret) *errcode_ret = CL_INVALID_OPERATION; return NULL; }
    return pfn(properties, num_devices, devices, pfn_notify, user_data, errcode_ret);
}

CL_API_ENTRY cl_int CL_API_CALL clReleaseContext(cl_context context) {
    RESOLVE_PTR(clReleaseContext, cl_int, (cl_context), CL_INVALID_CONTEXT, (context));
}

CL_API_ENTRY cl_command_queue CL_API_CALL clCreateCommandQueue(
        cl_context context, cl_device_id device, cl_command_queue_properties properties, cl_int * errcode_ret) {
    RESOLVE_PTR_ERR(clCreateCommandQueue, cl_command_queue,
        (cl_context, cl_device_id, cl_command_queue_properties, cl_int *),
        errcode_ret, (context, device, properties, errcode_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clReleaseCommandQueue(cl_command_queue command_queue) {
    RESOLVE_PTR(clReleaseCommandQueue, cl_int, (cl_command_queue), CL_INVALID_COMMAND_QUEUE, (command_queue));
}

CL_API_ENTRY cl_mem CL_API_CALL clCreateBuffer(
        cl_context context, cl_mem_flags flags, size_t size, void * host_ptr, cl_int * errcode_ret) {
    RESOLVE_PTR_ERR(clCreateBuffer, cl_mem,
        (cl_context, cl_mem_flags, size_t, void *, cl_int *),
        errcode_ret, (context, flags, size, host_ptr, errcode_ret));
}

CL_API_ENTRY cl_mem CL_API_CALL clCreateSubBuffer(
        cl_mem buffer, cl_mem_flags flags, cl_buffer_create_type buffer_create_type,
        const void * buffer_create_info, cl_int * errcode_ret) {
    RESOLVE_PTR_ERR(clCreateSubBuffer, cl_mem,
        (cl_mem, cl_mem_flags, cl_buffer_create_type, const void *, cl_int *),
        errcode_ret, (buffer, flags, buffer_create_type, buffer_create_info, errcode_ret));
}

CL_API_ENTRY cl_mem CL_API_CALL clCreateImage(
        cl_context context, cl_mem_flags flags, const cl_image_format * image_format,
        const cl_image_desc * image_desc, void * host_ptr, cl_int * errcode_ret) {
    RESOLVE_PTR_ERR(clCreateImage, cl_mem,
        (cl_context, cl_mem_flags, const cl_image_format *, const cl_image_desc *, void *, cl_int *),
        errcode_ret, (context, flags, image_format, image_desc, host_ptr, errcode_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clReleaseMemObject(cl_mem memobj) {
    RESOLVE_PTR(clReleaseMemObject, cl_int, (cl_mem), CL_INVALID_MEM_OBJECT, (memobj));
}

CL_API_ENTRY cl_program CL_API_CALL clCreateProgramWithSource(
        cl_context context, cl_uint count, const char ** strings, const size_t * lengths, cl_int * errcode_ret) {
    RESOLVE_PTR_ERR(clCreateProgramWithSource, cl_program,
        (cl_context, cl_uint, const char **, const size_t *, cl_int *),
        errcode_ret, (context, count, strings, lengths, errcode_ret));
}

CL_API_ENTRY cl_program CL_API_CALL clCreateProgramWithBinary(
        cl_context context, cl_uint num_devices, const cl_device_id * device_list,
        const size_t * lengths, const unsigned char ** binaries, cl_int * binary_status, cl_int * errcode_ret) {
    RESOLVE_PTR_ERR(clCreateProgramWithBinary, cl_program,
        (cl_context, cl_uint, const cl_device_id *, const size_t *, const unsigned char **, cl_int *, cl_int *),
        errcode_ret, (context, num_devices, device_list, lengths, binaries, binary_status, errcode_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clBuildProgram(
        cl_program program, cl_uint num_devices, const cl_device_id * device_list,
        const char * options, void (CL_CALLBACK * pfn_notify)(cl_program, void *), void * user_data) {
    typedef cl_int (*pfn_t)(cl_program, cl_uint, const cl_device_id *, const char *,
        void (CL_CALLBACK *)(cl_program, void *), void *);
    static pfn_t pfn = NULL;
    if (pfn == NULL) pfn = (pfn_t) resolve_cl("clBuildProgram");
    if (pfn == NULL) return CL_INVALID_OPERATION;
    return pfn(program, num_devices, device_list, options, pfn_notify, user_data);
}

CL_API_ENTRY cl_int CL_API_CALL clGetProgramBuildInfo(
        cl_program program, cl_device_id device, cl_program_build_info param_name,
        size_t param_value_size, void * param_value, size_t * param_value_size_ret) {
    RESOLVE_PTR(clGetProgramBuildInfo, cl_int,
        (cl_program, cl_device_id, cl_program_build_info, size_t, void *, size_t *),
        CL_INVALID_PROGRAM, (program, device, param_name, param_value_size, param_value, param_value_size_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clGetProgramInfo(
        cl_program program, cl_program_info param_name,
        size_t param_value_size, void * param_value, size_t * param_value_size_ret) {
    RESOLVE_PTR(clGetProgramInfo, cl_int,
        (cl_program, cl_program_info, size_t, void *, size_t *),
        CL_INVALID_PROGRAM, (program, param_name, param_value_size, param_value, param_value_size_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clReleaseProgram(cl_program program) {
    RESOLVE_PTR(clReleaseProgram, cl_int, (cl_program), CL_INVALID_PROGRAM, (program));
}

CL_API_ENTRY cl_kernel CL_API_CALL clCreateKernel(
        cl_program program, const char * kernel_name, cl_int * errcode_ret) {
    RESOLVE_PTR_ERR(clCreateKernel, cl_kernel,
        (cl_program, const char *, cl_int *),
        errcode_ret, (program, kernel_name, errcode_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clReleaseKernel(cl_kernel kernel) {
    RESOLVE_PTR(clReleaseKernel, cl_int, (cl_kernel), CL_INVALID_KERNEL, (kernel));
}

CL_API_ENTRY cl_int CL_API_CALL clSetKernelArg(
        cl_kernel kernel, cl_uint arg_index, size_t arg_size, const void * arg_value) {
    RESOLVE_PTR(clSetKernelArg, cl_int,
        (cl_kernel, cl_uint, size_t, const void *),
        CL_INVALID_KERNEL, (kernel, arg_index, arg_size, arg_value));
}

CL_API_ENTRY cl_int CL_API_CALL clGetKernelInfo(
        cl_kernel kernel, cl_kernel_info param_name,
        size_t param_value_size, void * param_value, size_t * param_value_size_ret) {
    RESOLVE_PTR(clGetKernelInfo, cl_int,
        (cl_kernel, cl_kernel_info, size_t, void *, size_t *),
        CL_INVALID_KERNEL, (kernel, param_name, param_value_size, param_value, param_value_size_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clGetKernelWorkGroupInfo(
        cl_kernel kernel, cl_device_id device, cl_kernel_work_group_info param_name,
        size_t param_value_size, void * param_value, size_t * param_value_size_ret) {
    RESOLVE_PTR(clGetKernelWorkGroupInfo, cl_int,
        (cl_kernel, cl_device_id, cl_kernel_work_group_info, size_t, void *, size_t *),
        CL_INVALID_KERNEL, (kernel, device, param_name, param_value_size, param_value, param_value_size_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clEnqueueNDRangeKernel(
        cl_command_queue command_queue, cl_kernel kernel, cl_uint work_dim,
        const size_t * global_work_offset, const size_t * global_work_size, const size_t * local_work_size,
        cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event) {
    RESOLVE_PTR(clEnqueueNDRangeKernel, cl_int,
        (cl_command_queue, cl_kernel, cl_uint, const size_t *, const size_t *, const size_t *, cl_uint, const cl_event *, cl_event *),
        CL_INVALID_COMMAND_QUEUE, (command_queue, kernel, work_dim, global_work_offset, global_work_size, local_work_size, num_events_in_wait_list, event_wait_list, event));
}

CL_API_ENTRY cl_int CL_API_CALL clEnqueueReadBuffer(
        cl_command_queue command_queue, cl_mem buffer, cl_bool blocking_read,
        size_t offset, size_t size, void * ptr,
        cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event) {
    RESOLVE_PTR(clEnqueueReadBuffer, cl_int,
        (cl_command_queue, cl_mem, cl_bool, size_t, size_t, void *, cl_uint, const cl_event *, cl_event *),
        CL_INVALID_COMMAND_QUEUE, (command_queue, buffer, blocking_read, offset, size, ptr, num_events_in_wait_list, event_wait_list, event));
}

CL_API_ENTRY cl_int CL_API_CALL clEnqueueWriteBuffer(
        cl_command_queue command_queue, cl_mem buffer, cl_bool blocking_write,
        size_t offset, size_t size, const void * ptr,
        cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event) {
    RESOLVE_PTR(clEnqueueWriteBuffer, cl_int,
        (cl_command_queue, cl_mem, cl_bool, size_t, size_t, const void *, cl_uint, const cl_event *, cl_event *),
        CL_INVALID_COMMAND_QUEUE, (command_queue, buffer, blocking_write, offset, size, ptr, num_events_in_wait_list, event_wait_list, event));
}

CL_API_ENTRY cl_int CL_API_CALL clEnqueueCopyBuffer(
        cl_command_queue command_queue, cl_mem src_buffer, cl_mem dst_buffer,
        size_t src_offset, size_t dst_offset, size_t size,
        cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event) {
    RESOLVE_PTR(clEnqueueCopyBuffer, cl_int,
        (cl_command_queue, cl_mem, cl_mem, size_t, size_t, size_t, cl_uint, const cl_event *, cl_event *),
        CL_INVALID_COMMAND_QUEUE, (command_queue, src_buffer, dst_buffer, src_offset, dst_offset, size, num_events_in_wait_list, event_wait_list, event));
}

CL_API_ENTRY cl_int CL_API_CALL clEnqueueFillBuffer(
        cl_command_queue command_queue, cl_mem buffer, const void * pattern, size_t pattern_size,
        size_t offset, size_t size,
        cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event) {
    RESOLVE_PTR(clEnqueueFillBuffer, cl_int,
        (cl_command_queue, cl_mem, const void *, size_t, size_t, size_t, cl_uint, const cl_event *, cl_event *),
        CL_INVALID_COMMAND_QUEUE, (command_queue, buffer, pattern, pattern_size, offset, size, num_events_in_wait_list, event_wait_list, event));
}

CL_API_ENTRY void * CL_API_CALL clEnqueueMapBuffer(
        cl_command_queue command_queue, cl_mem buffer, cl_bool blocking_map, cl_map_flags map_flags,
        size_t offset, size_t size,
        cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event, cl_int * errcode_ret) {
    RESOLVE_PTR_ERR(clEnqueueMapBuffer, void *,
        (cl_command_queue, cl_mem, cl_bool, cl_map_flags, size_t, size_t, cl_uint, const cl_event *, cl_event *, cl_int *),
        errcode_ret, (command_queue, buffer, blocking_map, map_flags, offset, size, num_events_in_wait_list, event_wait_list, event, errcode_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clEnqueueUnmapMemObject(
        cl_command_queue command_queue, cl_mem memobj, void * mapped_ptr,
        cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event) {
    RESOLVE_PTR(clEnqueueUnmapMemObject, cl_int,
        (cl_command_queue, cl_mem, void *, cl_uint, const cl_event *, cl_event *),
        CL_INVALID_COMMAND_QUEUE, (command_queue, memobj, mapped_ptr, num_events_in_wait_list, event_wait_list, event));
}

CL_API_ENTRY cl_int CL_API_CALL clEnqueueMarkerWithWaitList(
        cl_command_queue command_queue, cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event) {
    RESOLVE_PTR(clEnqueueMarkerWithWaitList, cl_int,
        (cl_command_queue, cl_uint, const cl_event *, cl_event *),
        CL_INVALID_COMMAND_QUEUE, (command_queue, num_events_in_wait_list, event_wait_list, event));
}

CL_API_ENTRY cl_int CL_API_CALL clEnqueueBarrierWithWaitList(
        cl_command_queue command_queue, cl_uint num_events_in_wait_list, const cl_event * event_wait_list, cl_event * event) {
    RESOLVE_PTR(clEnqueueBarrierWithWaitList, cl_int,
        (cl_command_queue, cl_uint, const cl_event *, cl_event *),
        CL_INVALID_COMMAND_QUEUE, (command_queue, num_events_in_wait_list, event_wait_list, event));
}

CL_API_ENTRY cl_int CL_API_CALL clWaitForEvents(cl_uint num_events, const cl_event * event_list) {
    RESOLVE_PTR(clWaitForEvents, cl_int, (cl_uint, const cl_event *), CL_INVALID_EVENT, (num_events, event_list));
}

CL_API_ENTRY cl_int CL_API_CALL clGetEventProfilingInfo(
        cl_event event, cl_profiling_info param_name,
        size_t param_value_size, void * param_value, size_t * param_value_size_ret) {
    RESOLVE_PTR(clGetEventProfilingInfo, cl_int,
        (cl_event, cl_profiling_info, size_t, void *, size_t *),
        CL_INVALID_EVENT, (event, param_name, param_value_size, param_value, param_value_size_ret));
}

CL_API_ENTRY cl_int CL_API_CALL clReleaseEvent(cl_event event) {
    RESOLVE_PTR(clReleaseEvent, cl_int, (cl_event), CL_INVALID_EVENT, (event));
}

CL_API_ENTRY cl_int CL_API_CALL clFlush(cl_command_queue command_queue) {
    RESOLVE_PTR(clFlush, cl_int, (cl_command_queue), CL_INVALID_COMMAND_QUEUE, (command_queue));
}

CL_API_ENTRY cl_int CL_API_CALL clFinish(cl_command_queue command_queue) {
    RESOLVE_PTR(clFinish, cl_int, (cl_command_queue), CL_INVALID_COMMAND_QUEUE, (command_queue));
}
