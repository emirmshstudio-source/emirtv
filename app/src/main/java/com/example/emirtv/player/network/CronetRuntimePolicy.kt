package com.example.emirtv.player.network

/** MuMu x86 trips Cronet 143 timestamp invariants in native and Java metrics paths. */
internal object CronetRuntimePolicy {
    fun supportsNativeCronet(abis: List<String>, hasNemuRuntime: Boolean): Boolean =
        !(hasNemuRuntime && abis.any { it == "x86" || it == "x86_64" })
}
