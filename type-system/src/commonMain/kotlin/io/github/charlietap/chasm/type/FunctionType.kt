package io.github.charlietap.chasm.type

data class FunctionType(
    val params: ResultType,
    val results: ResultType,
) : Type
