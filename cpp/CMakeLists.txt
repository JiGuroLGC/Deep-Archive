set(CMAKE_C_COMPILER_WORKS TRUE)
set(CMAKE_CXX_COMPILER_WORKS TRUE)
cmake_minimum_required(VERSION 3.10)

project(deeparchive)

add_library(
    deeparchive
    SHARED
    deeparchive.cpp
)

target_compile_definitions(
    deeparchive
    PRIVATE
    ANDROID_NDK
)

# 关键：隐藏所有符号，只导出 JNI_OnLoad / JNI_OnUnload
target_compile_options(
    deeparchive
    PRIVATE
    -fvisibility=hidden
    -O2
)

# 删除 log 依赖（已移除所有 Log 调用）
# target_link_libraries 删除了 log
