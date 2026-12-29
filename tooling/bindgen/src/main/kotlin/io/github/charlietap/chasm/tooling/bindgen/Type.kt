package io.github.charlietap.chasm.tooling.bindgen

interface Type

enum class Scalar : Type {
    Integer,
    Long,
    Float,
    Double,
    String,
    Unit,
}

data object Reference : Type
