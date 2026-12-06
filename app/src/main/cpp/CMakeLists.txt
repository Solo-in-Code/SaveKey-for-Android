# SPDX-License-Identifier: AGPL-3.0-or-later
# Native Argon2 for faster unlocking (see NativeArgon2.kt).
cmake_minimum_required(VERSION 3.18)
project(savekey_argon2 C)

add_library(savekey_argon2 SHARED
    savekey_argon2.c
    argon2/src/argon2.c
    argon2/src/core.c
    argon2/src/encoding.c
    argon2/src/thread.c
    argon2/src/ref.c
    argon2/src/blake2/blake2b.c
)

target_include_directories(savekey_argon2 PRIVATE argon2/include argon2/src)
# JNIEXPORT keeps the bridge function visible; everything else stays internal.
target_compile_options(savekey_argon2 PRIVATE -O3 -fvisibility=hidden)
# Reproducible builds: the library must not depend on the folder SaveKey is built in. Paths in
# debug information are made relative, and there is no build ID (a hash that includes them).
target_compile_options(savekey_argon2 PRIVATE
    "-ffile-prefix-map=${CMAKE_SOURCE_DIR}=."
    "-ffile-prefix-map=${CMAKE_BINARY_DIR}=build")
target_link_options(savekey_argon2 PRIVATE "-Wl,--build-id=none")
target_link_libraries(savekey_argon2 PRIVATE log)
