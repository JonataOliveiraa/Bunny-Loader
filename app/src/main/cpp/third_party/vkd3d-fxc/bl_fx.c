/* Credits: Bloa (CoraCora), on-device .fx compiler for Bunny Loader. */
/* Flat C entry point so C# can P/Invoke the compiler without marshaling vkd3d's structs.
 * Compiles HLSL effect source (.fx) to a Direct3D 9 fx_2_0 binary (.fxc). */
#include <stdlib.h>
#include <string.h>
#include "bl_fx.h"
#include "vkd3d_shader.h"

struct bl_includes
{
    bl_fx_open open;
    bl_fx_close close;
    void *context;
};

/* BL: never falls back to vkd3d's default, which opens any path of the process. */
static int bl_open_include(const char *filename, bool local, const char *parent_data,
        void *context, struct vkd3d_shader_code *out)
{
    struct bl_includes *includes = context;
    const void *data = NULL;
    int size = 0;

    if (!includes->open || includes->open(filename, parent_data, includes->context, &data, &size) || !data)
        return VKD3D_ERROR;
    out->code = data;
    out->size = (size_t)size;
    return VKD3D_OK;
}

static void bl_close_include(const struct vkd3d_shader_code *code, void *context)
{
    struct bl_includes *includes = context;

    includes->close(code->code, includes->context);
}

/* Returns >= 0 on success. On success *out/*out_len hold the effect binary
 * (free with bl_fx_free). *log is the compiler's messages or NULL (free with bl_fx_free). */
VKD3D_SHADER_API int bl_fx_compile(const char *src, int len, const char *name,
        bl_fx_open open, bl_fx_close close, void *context,
        unsigned char **out, int *out_len, char **log)
{
    struct bl_includes includes = {open, close, context};
    struct vkd3d_shader_preprocess_info preprocess = {0};
    struct vkd3d_shader_hlsl_source_info hlsl = {0};
    struct vkd3d_shader_compile_info info = {0};
    struct vkd3d_shader_code code = {0};
    char *msgs = NULL;
    int r;

    *out = NULL;
    *out_len = 0;
    *log = NULL;

    preprocess.type = VKD3D_SHADER_STRUCTURE_TYPE_PREPROCESS_INFO;
    preprocess.pfn_open_include = bl_open_include;
    preprocess.pfn_close_include = bl_close_include;
    preprocess.include_context = &includes;

    hlsl.type = VKD3D_SHADER_STRUCTURE_TYPE_HLSL_SOURCE_INFO;
    hlsl.next = &preprocess;
    hlsl.profile = "fx_2_0";

    info.type = VKD3D_SHADER_STRUCTURE_TYPE_COMPILE_INFO;
    info.next = &hlsl;
    info.source.code = src;
    info.source.size = (size_t)len;
    info.source_type = VKD3D_SHADER_SOURCE_HLSL;
    info.target_type = VKD3D_SHADER_TARGET_FX;
    info.log_level = VKD3D_SHADER_LOG_INFO;
    info.source_name = name;

    r = vkd3d_shader_compile(&info, &code, &msgs);
    if (msgs)
    {
        *log = strdup(msgs);
        vkd3d_shader_free_messages(msgs);
    }
    if (r >= 0)
    {
        *out = malloc(code.size ? code.size : 1);
        if (!*out)
            r = VKD3D_ERROR_OUT_OF_MEMORY;
        else
        {
            memcpy(*out, code.code, code.size);
            *out_len = (int)code.size;
        }
        vkd3d_shader_free_shader_code(&code);
    }
    return r;
}

VKD3D_SHADER_API void bl_fx_free(void *p)
{
    free(p);
}
