# Codificador Ogg Vorbis para la app.
# libogg y libvorbis se descargan de xiph.org (GitHub) durante la compilación
# y se compilan directamente desde sus fuentes.
cmake_minimum_required(VERSION 3.22.1)
project(saberogg C)

include(FetchContent)
set(FETCHCONTENT_QUIET OFF)

FetchContent_Declare(ogg
    URL https://github.com/xiph/ogg/archive/refs/tags/v1.3.5.tar.gz)
FetchContent_Declare(vorbis
    URL https://github.com/xiph/vorbis/archive/refs/tags/v1.3.7.tar.gz)

# Solo descargamos: no usamos sus propios CMakeLists.
FetchContent_GetProperties(ogg)
if(NOT ogg_POPULATED)
    FetchContent_Populate(ogg)
endif()
FetchContent_GetProperties(vorbis)
if(NOT vorbis_POPULATED)
    FetchContent_Populate(vorbis)
endif()

# config_types.h lo genera normalmente el "configure" de libogg
set(GEN_DIR ${CMAKE_CURRENT_BINARY_DIR}/gen)
file(WRITE ${GEN_DIR}/ogg/config_types.h
"#ifndef __CONFIG_TYPES_H__
#define __CONFIG_TYPES_H__
#include <stdint.h>
typedef int16_t ogg_int16_t;
typedef uint16_t ogg_uint16_t;
typedef int32_t ogg_int32_t;
typedef uint32_t ogg_uint32_t;
typedef int64_t ogg_int64_t;
typedef uint64_t ogg_uint64_t;
#endif
")

set(OGG_SOURCES
    ${ogg_SOURCE_DIR}/src/bitwise.c
    ${ogg_SOURCE_DIR}/src/framing.c)

set(VORBIS_LIB ${vorbis_SOURCE_DIR}/lib)
set(VORBIS_SOURCES
    ${VORBIS_LIB}/analysis.c
    ${VORBIS_LIB}/bitrate.c
    ${VORBIS_LIB}/block.c
    ${VORBIS_LIB}/codebook.c
    ${VORBIS_LIB}/envelope.c
    ${VORBIS_LIB}/floor0.c
    ${VORBIS_LIB}/floor1.c
    ${VORBIS_LIB}/info.c
    ${VORBIS_LIB}/lookup.c
    ${VORBIS_LIB}/lpc.c
    ${VORBIS_LIB}/lsp.c
    ${VORBIS_LIB}/mapping0.c
    ${VORBIS_LIB}/mdct.c
    ${VORBIS_LIB}/psy.c
    ${VORBIS_LIB}/registry.c
    ${VORBIS_LIB}/res0.c
    ${VORBIS_LIB}/sharedbook.c
    ${VORBIS_LIB}/smallft.c
    ${VORBIS_LIB}/synthesis.c
    ${VORBIS_LIB}/vorbisenc.c
    ${VORBIS_LIB}/window.c)

add_library(saberogg SHARED
    ${OGG_SOURCES}
    ${VORBIS_SOURCES}
    ogg_encoder.c
    vorbis_jni.c)

target_include_directories(saberogg PRIVATE
    ${GEN_DIR}
    ${ogg_SOURCE_DIR}/include
    ${vorbis_SOURCE_DIR}/include
    ${VORBIS_LIB}
    ${CMAKE_CURRENT_SOURCE_DIR})

target_compile_definitions(saberogg PRIVATE HAVE_ALLOCA_H=1)
target_compile_options(saberogg PRIVATE -O2 -w)
target_link_libraries(saberogg m)
