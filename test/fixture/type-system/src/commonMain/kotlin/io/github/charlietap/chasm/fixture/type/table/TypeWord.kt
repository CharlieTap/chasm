package io.github.charlietap.chasm.fixture.type.table

import io.github.charlietap.chasm.type.table.TypeWord

fun typeWord(): TypeWord = i32TypeWord()

fun i32TypeWord() = TypeWord.number(TypeWord.I32)

fun i64TypeWord() = TypeWord.number(TypeWord.I64)

fun f32TypeWord() = TypeWord.number(TypeWord.F32)

fun f64TypeWord() = TypeWord.number(TypeWord.F64)

fun v128TypeWord() = TypeWord.number(TypeWord.V128)

fun i8TypeWord() = TypeWord.number(TypeWord.I8)

fun i16TypeWord() = TypeWord.number(TypeWord.I16)

fun referenceTypeWord(): TypeWord = abstractTypeWord()

fun abstractTypeWord(
    code: Int = TypeWord.FUNC,
    nullable: Boolean = false,
) = TypeWord.abstract(
    code = code,
    nullable = nullable,
)

fun concreteTypeWord(
    id: Int = 0,
    nullable: Boolean = false,
) = TypeWord.concrete(
    id = id,
    nullable = nullable,
)
