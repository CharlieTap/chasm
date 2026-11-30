package io.github.charlietap.chasm.corpus

import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi

@OptIn(NativeRuntimeApi::class)
class NativeSettling : RuntimeSettling {

    override fun settle() {
        GC.collect()
    }
}
