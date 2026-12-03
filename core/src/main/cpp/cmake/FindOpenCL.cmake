set(OpenCL_FOUND TRUE)
set(OpenCL_INCLUDE_DIR "${AGENTX_OPENCL_INCLUDE_DIR}")
set(OpenCL_INCLUDE_DIRS "${AGENTX_OPENCL_INCLUDE_DIR}")
set(OpenCL_LIBRARIES agentx_opencl_shim dl)
set(OpenCL_LIBRARY agentx_opencl_shim)
set(OpenCL_VERSION_STRING "2.0")
set(OpenCL_VERSION_MAJOR 2)
set(OpenCL_VERSION_MINOR 0)

if(NOT TARGET OpenCL::OpenCL)
    add_library(OpenCL::OpenCL INTERFACE IMPORTED)
    set_target_properties(OpenCL::OpenCL PROPERTIES
        INTERFACE_LINK_LIBRARIES "agentx_opencl_shim;dl"
        INTERFACE_INCLUDE_DIRECTORIES "${AGENTX_OPENCL_INCLUDE_DIR}"
    )
endif()

include(FindPackageHandleStandardArgs)
find_package_handle_standard_args(OpenCL
    FOUND_VAR OpenCL_FOUND
    REQUIRED_VARS OpenCL_INCLUDE_DIR OpenCL_LIBRARIES
    VERSION_VAR OpenCL_VERSION_STRING
)
