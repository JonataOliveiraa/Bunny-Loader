# Credits: Bloa (CoraCora), on-device .fx compiler for Bunny Loader.
# vkd3d-shader (trimmed, with an fx_2_0 writer) as its own shared library: libvkd3d-shader.so
# Kept separate from libbunny.so on purpose (vkd3d is LGPL-2.1).

set(VKD3D_DIR ${CMAKE_CURRENT_SOURCE_DIR})
file(GLOB VKD3D_SOURCES CONFIGURE_DEPENDS
    ${VKD3D_DIR}/src/libs/vkd3d-common/*.c
    ${VKD3D_DIR}/src/libs/vkd3d-shader/*.c
    ${VKD3D_DIR}/src/generated/*.c)

add_library(vkd3d-shader SHARED ${VKD3D_SOURCES} ${VKD3D_DIR}/bl_fx.c)

target_include_directories(vkd3d-shader INTERFACE ${VKD3D_DIR})
target_include_directories(vkd3d-shader PRIVATE
    ${VKD3D_DIR}/config
    ${VKD3D_DIR}/config/private
    ${VKD3D_DIR}/src/include
    ${VKD3D_DIR}/src/include/private
    ${VKD3D_DIR}/src
    ${VKD3D_DIR}/src/libs/vkd3d-shader
    ${VKD3D_DIR}/src/generated)

target_compile_definitions(vkd3d-shader PRIVATE
    _GNU_SOURCE
    LIBVKD3D_SHADER_SOURCE
    VKD3D_DEBUG_ENV=VKD3D_SHADER_DEBUG)

target_compile_options(vkd3d-shader PRIVATE -O2 -w -fvisibility=hidden)
target_link_libraries(vkd3d-shader PRIVATE m)
target_link_options(vkd3d-shader PRIVATE -Wl,-z,max-page-size=16384)
