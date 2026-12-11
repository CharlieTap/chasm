package io.github.charlietap.chasm.config

import kotlin.jvm.JvmField

class CustomSection private constructor(val name: String) {

    override fun equals(other: Any?): Boolean {
        return other is CustomSection && other.name == name
    }

    override fun hashCode(): Int {
        return name.hashCode()
    }

    override fun toString(): String {
        return "CustomSection($name)"
    }

    companion object {
        @JvmField
        val Name = CustomSection("name")
    }
}
