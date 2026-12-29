#pragma once

#ifdef __cplusplus
extern "C" {
#endif

/* BL: #include support. parent is NULL in the main file, or the data of the including file.
 * open returns 0 on success; the data stays valid until close. */
typedef int (*bl_fx_open)(const char *name, const void *parent, void *context, const void **data, int *size);
typedef void (*bl_fx_close)(const void *data, void *context);

int bl_fx_compile(const char *src, int len, const char *name,
        bl_fx_open open, bl_fx_close close, void *context,
        unsigned char **out, int *out_len, char **log);
void bl_fx_free(void *p);

#ifdef __cplusplus
}
#endif
