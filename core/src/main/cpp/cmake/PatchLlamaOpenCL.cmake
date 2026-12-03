# Idempotent patch for upstream ggml-opencl.cpp on Adreno A6X / non-dp4a GPUs:
# 1. Strip A7x+ __attribute__((qcom_wave_pair_mode(...))) on A6X GPUs (e.g. Adreno 619).
# 2. Gate the 10 unguarded gemm_noshuffle_*_q8_1_dp4a kernels behind has_integer_dot,
#    matching their dispatchers (which already check !gemm || !has_integer_dot).
function(patch_llama_opencl llama_src_dir)
    set(target_file "${llama_src_dir}/ggml/src/ggml-opencl/ggml-opencl.cpp")
    if(NOT EXISTS "${target_file}")
        return()
    endif()

    file(READ "${target_file}" src)
    set(orig "${src}")

    string(FIND "${src}" "sanitized_program.assign(program_buffer)" has_a6x_sanitize)
    if(has_a6x_sanitize EQUAL -1)
        set(old_hdr_lf "static cl_program build_program_from_source(ggml_backend_opencl_context * backend_ctx, const char* program_buffer, const std::string &compile_opts, bool fatal = true) {\n    cl_context   ctx = backend_ctx->context;\n    cl_device_id dev = backend_ctx->device;")
        set(old_hdr_crlf "static cl_program build_program_from_source(ggml_backend_opencl_context * backend_ctx, const char* program_buffer, const std::string &compile_opts, bool fatal = true) {\r\n    cl_context   ctx = backend_ctx->context;\r\n    cl_device_id dev = backend_ctx->device;")
        set(new_hdr "static cl_program build_program_from_source(ggml_backend_opencl_context * backend_ctx, const char* program_buffer, const std::string &compile_opts, bool fatal = true) {\n    std::string sanitized_program;\n    if (backend_ctx->adreno_gen == ADRENO_GPU_GEN::A6X && program_buffer != nullptr && strstr(program_buffer, \"qcom_wave_pair_mode\") != nullptr) {\n        sanitized_program.assign(program_buffer);\n        for (const char * attr : {\"qcom_wave_pair_mode(1)\", \"qcom_wave_pair_mode(2)\"}) {\n            size_t pos = 0;\n            const size_t len = strlen(attr);\n            while ((pos = sanitized_program.find(attr, pos)) != std::string::npos) {\n                sanitized_program.replace(pos, len, len, ' ');\n            }\n        }\n        program_buffer = sanitized_program.c_str();\n    }\n    cl_context   ctx = backend_ctx->context;\n    cl_device_id dev = backend_ctx->device;")
        string(REPLACE "${old_hdr_crlf}" "${new_hdr}" src "${src}")
        string(REPLACE "${old_hdr_lf}" "${new_hdr}" src "${src}")
    endif()

    foreach(q IN ITEMS q3_k q2_0 iq4_xs iq1_s iq1_m iq3_s iq3_xxs iq2_s iq2_xs iq2_xxs)
        set(marker_patched "    // gemm_noshuffle_${q}_q8_1_dp4a\n    if (backend_ctx->has_integer_dot) {")
        set(marker_patched_crlf "    // gemm_noshuffle_${q}_q8_1_dp4a\r\n    if (backend_ctx->has_integer_dot) {")
        string(FIND "${src}" "${marker_patched}" idx_lf)
        string(FIND "${src}" "${marker_patched_crlf}" idx_crlf)
        if(idx_lf EQUAL -1 AND idx_crlf EQUAL -1)
            set(old_lf "    // gemm_noshuffle_${q}_q8_1_dp4a\n    {")
            set(old_crlf "    // gemm_noshuffle_${q}_q8_1_dp4a\r\n    {")
            string(REPLACE "${old_crlf}" "${marker_patched}" src "${src}")
            string(REPLACE "${old_lf}" "${marker_patched}" src "${src}")
        endif()
    endforeach()

    if(NOT "${src}" STREQUAL "${orig}")
        file(WRITE "${target_file}" "${src}")
        message(STATUS "AgentX: Patched ggml-opencl.cpp for Adreno A6X / non-dp4a OpenCL compatibility.")
    endif()
endfunction()
