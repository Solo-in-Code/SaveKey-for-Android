// SPDX-License-Identifier: AGPL-3.0-or-later
//
// Bridge from Kotlin (io.github.soloincode.savekey.NativeArgon2) to the reference Argon2 code.
// Runs the lanes on separate threads, which is what makes unlocking several times faster
// than the pure-Java fallback.

#include <jni.h>
#include <stdlib.h>
#include <string.h>

#include "argon2.h"

/* Copies a Java byte array to native memory; empty or null arrays give NULL with length 0. */
static uint8_t *copy_bytes(JNIEnv *env, jbyteArray array, uint32_t *length) {
    *length = 0;
    if (array == NULL) return NULL;
    jsize n = (*env)->GetArrayLength(env, array);
    if (n <= 0) return NULL;
    uint8_t *buffer = (uint8_t *) malloc((size_t) n);
    if (buffer == NULL) return NULL;
    (*env)->GetByteArrayRegion(env, array, 0, n, (jbyte *) buffer);
    *length = (uint32_t) n;
    return buffer;
}

/* Overwrites and frees a copy of a secret. */
static void wipe_free(uint8_t *buffer, uint32_t length) {
    if (buffer == NULL) return;
    volatile uint8_t *p = buffer;
    while (length--) *p++ = 0;
    free(buffer);
}

static void throw_error(JNIEnv *env, const char *message) {
    jclass cls = (*env)->FindClass(env, "java/lang/IllegalArgumentException");
    if (cls != NULL) (*env)->ThrowNew(env, cls, message);
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_soloincode_savekey_NativeArgon2_hash(
        JNIEnv *env, jclass clazz,
        jbyteArray password, jbyteArray salt, jbyteArray secret, jbyteArray associated_data,
        jint iterations, jint memory_kib, jint parallelism, jint output_length,
        jint variant, jint version) {
    (void) clazz;
    if (output_length < ARGON2_MIN_OUTLEN || iterations < 1 || memory_kib < 1 || parallelism < 1) {
        throw_error(env, "invalid Argon2 parameters");
        return NULL;
    }

    uint32_t pwd_len, salt_len, secret_len, ad_len;
    uint8_t *pwd = copy_bytes(env, password, &pwd_len);
    uint8_t *salt_bytes = copy_bytes(env, salt, &salt_len);
    uint8_t *secret_bytes = copy_bytes(env, secret, &secret_len);
    uint8_t *ad = copy_bytes(env, associated_data, &ad_len);
    uint8_t *out = (uint8_t *) malloc((size_t) output_length);

    jbyteArray result = NULL;
    if (out == NULL) {
        throw_error(env, "out of memory");
    } else {
        argon2_context ctx;
        memset(&ctx, 0, sizeof(ctx));
        ctx.out = out;
        ctx.outlen = (uint32_t) output_length;
        ctx.pwd = pwd;
        ctx.pwdlen = pwd_len;
        ctx.salt = salt_bytes;
        ctx.saltlen = salt_len;
        ctx.secret = secret_bytes;
        ctx.secretlen = secret_len;
        ctx.ad = ad;
        ctx.adlen = ad_len;
        ctx.t_cost = (uint32_t) iterations;
        ctx.m_cost = (uint32_t) memory_kib;
        ctx.lanes = (uint32_t) parallelism;
        ctx.threads = (uint32_t) parallelism;
        ctx.version = (uint32_t) version;
        ctx.allocate_cbk = NULL;
        ctx.free_cbk = NULL;
        ctx.flags = ARGON2_DEFAULT_FLAGS;

        argon2_type type = variant == 0 ? Argon2_d : (variant == 1 ? Argon2_i : Argon2_id);
        int rc = argon2_ctx(&ctx, type);
        if (rc == ARGON2_OK) {
            result = (*env)->NewByteArray(env, output_length);
            if (result != NULL) (*env)->SetByteArrayRegion(env, result, 0, output_length, (const jbyte *) out);
        } else if (rc == ARGON2_MEMORY_ALLOCATION_ERROR) {
            jclass oom = (*env)->FindClass(env, "java/lang/OutOfMemoryError");
            if (oom != NULL) (*env)->ThrowNew(env, oom, "Argon2 memory");
        } else {
            throw_error(env, argon2_error_message(rc));
        }
    }

    wipe_free(out, out == NULL ? 0 : (uint32_t) output_length);
    wipe_free(pwd, pwd_len);
    wipe_free(salt_bytes, salt_len);
    wipe_free(secret_bytes, secret_len);
    wipe_free(ad, ad_len);
    return result;
}
