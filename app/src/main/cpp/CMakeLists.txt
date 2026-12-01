cmake_minimum_required(VERSION 3.22.1)
project(rpgforge_native LANGUAGES CXX)

add_library(rpgforge_native SHARED
    rgss_jni_bridge.cpp
    easyrpg_jni_bridge.cpp
    framegen_native.cpp
    memory_scanner.cpp
)

find_library(log-lib log)

target_link_libraries(rpgforge_native
    ${log-lib}
    dl
)
