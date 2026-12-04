package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
const val MODULE_EXTENSION = "chasmmodule"

@InternalChasmApi
fun moduleResource(resourceRoot: String): String {
    return "$resourceRoot.$MODULE_EXTENSION"
}

@InternalChasmApi
fun dexFileName(index: Int): String {
    return if (index == 0) "classes.dex" else "classes${index + 1}.dex"
}
