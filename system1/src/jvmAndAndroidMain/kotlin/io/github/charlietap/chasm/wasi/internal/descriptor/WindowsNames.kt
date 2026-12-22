package io.github.charlietap.chasm.wasi.internal.descriptor

private const val RESERVED_CHARACTERS = "\"*/:<>?\\|"

private val devices = setOf("CON", "PRN", "AUX", "NUL", "CONIN$", "CONOUT$")
private val ports = Regex("(COM|LPT)[1-9\u00B9\u00B2\u00B3]")

internal fun isPlainWindowsName(name: String): Boolean {

    if (name == ".") {
        return true
    }

    val device = name.substringBefore('.').trimEnd(' ').uppercase()

    return when {
        name.any { character -> character < ' ' || character in RESERVED_CHARACTERS } -> false
        name.endsWith('.') || name.endsWith(' ') -> false
        else -> device !in devices && !ports.matches(device)
    }
}
