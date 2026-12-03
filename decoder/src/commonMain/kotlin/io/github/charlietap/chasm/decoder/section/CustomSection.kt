package io.github.charlietap.chasm.decoder.section

import io.github.charlietap.chasm.ast.module.Custom

internal data class CustomSection(
    val custom: Custom,
    val payload: UByteArray,
) : Section
