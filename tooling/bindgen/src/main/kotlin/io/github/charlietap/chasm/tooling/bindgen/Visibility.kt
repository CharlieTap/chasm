package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.KModifier

enum class InterfaceVisibility {
    INTERNAL,
    PUBLIC,
}

internal val InterfaceVisibility.modifier: KModifier
    get() {
        return when (this) {
            InterfaceVisibility.INTERNAL -> KModifier.INTERNAL
            InterfaceVisibility.PUBLIC -> KModifier.PUBLIC
        }
    }
