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
target_link_libraries(savekey_argon2 PRIVATE log)
