// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey

import io.github.soloincode.savekey.core.Argon2
import io.github.soloincode.savekey.core.Argon2Variant

/**
 * Argon2 in native code (the reference C implementation, one thread per lane). Several times
 * faster than the pure-Java code the engine uses by default, which matters because Argon2 is
 * most of the time spent unlocking.
 */
object NativeArgon2 {
    @JvmStatic
    external fun hash(
        password: ByteArray, salt: ByteArray, secret: ByteArray, associatedData: ByteArray,
        iterations: Int, memoryKiB: Int, parallelism: Int, outputLength: Int,
        variant: Int, version: Int,
    ): ByteArray

    /** Makes the engine use native Argon2. If the library can't load, Bouncy Castle stays in use. */
    fun install(): Boolean = try {
        System.loadLibrary("savekey_argon2")
        Argon2.implementation = Argon2.Implementation { password, salt, secret, ad, iterations, memoryKiB, parallelism, outputLength, variant, version ->
            hash(
                password, salt, secret, ad, iterations, memoryKiB, parallelism, outputLength,
                when (variant) {
                    Argon2Variant.D -> 0
                    Argon2Variant.I -> 1
                    Argon2Variant.ID -> 2
                },
                version,
            )
        }
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }
}
