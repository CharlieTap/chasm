package io.github.charlietap.chasm.wasi.internal

internal expect fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long) -> Int,
)

internal expect fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Int) -> Int,
)

internal expect fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Long) -> Int,
)

internal expect fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Long, Int) -> Int,
)

internal expect fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Int, Int) -> Int,
)

internal expect fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Long, Int) -> Int,
)

internal expect fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Long, Long, Int) -> Int,
)

internal expect fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Int, Long, Long, Int, Int) -> Int,
)
