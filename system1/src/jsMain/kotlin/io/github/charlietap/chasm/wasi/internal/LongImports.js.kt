package io.github.charlietap.chasm.wasi.internal

private val longIsBigInt = jsTypeOf(0L.asDynamic()) == "bigint"

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long) -> Int,
) {
    target.asDynamic()[name] = { a: Int, b: dynamic ->
        guarded(guard) { call(a, toLong(b)) }
    }
}

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Int) -> Int,
) {
    target.asDynamic()[name] = { a: Int, b: dynamic, c: Int ->
        guarded(guard) { call(a, toLong(b), c) }
    }
}

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Long) -> Int,
) {
    target.asDynamic()[name] = { a: Int, b: dynamic, c: dynamic ->
        guarded(guard) { call(a, toLong(b), toLong(c)) }
    }
}

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Long, Int) -> Int,
) {
    target.asDynamic()[name] = { a: Int, b: dynamic, c: dynamic, d: Int ->
        guarded(guard) { call(a, toLong(b), toLong(c), d) }
    }
}

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Int, Int) -> Int,
) {
    target.asDynamic()[name] = { a: Int, b: dynamic, c: Int, d: Int ->
        guarded(guard) { call(a, toLong(b), c, d) }
    }
}

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Long, Int) -> Int,
) {
    target.asDynamic()[name] = { a: Int, b: Int, c: Int, d: dynamic, e: Int ->
        guarded(guard) { call(a, b, c, toLong(d), e) }
    }
}

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Long, Long, Int) -> Int,
) {
    target.asDynamic()[name] = { a: Int, b: Int, c: Int, d: Int, e: dynamic, f: dynamic, g: Int ->
        guarded(guard) { call(a, b, c, d, toLong(e), toLong(f), g) }
    }
}

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Int, Long, Long, Int, Int) -> Int,
) {
    target.asDynamic()[name] = { a: Int, b: Int, c: Int, d: Int, e: Int, f: dynamic, g: dynamic, h: Int, i: Int ->
        guarded(guard) { call(a, b, c, d, e, toLong(f), toLong(g), h, i) }
    }
}

private inline fun guarded(
    guard: MemoryGuard,
    call: () -> Int,
): dynamic {

    val memoryGuard = guard.asDynamic()

    return try {
        memoryGuard.check()
        call()
    } catch (error: dynamic) {
        memoryGuard.failure = error
        memoryGuard.memory = null
        memoryGuard.stop()
    }
}

private fun toLong(value: dynamic): Long {

    if (longIsBigInt) {
        return value.unsafeCast<Long>()
    }

    return longFromHalves(value)
}

internal fun longFromHalves(value: dynamic): Long {

    val low: Int = js("Number(BigInt.asIntN(32, value))")
    val high: Int = js("Number(BigInt.asIntN(32, value >> BigInt(32)))")

    return (low.toLong() and 0xFFFFFFFFL) or (high.toLong() shl Int.SIZE_BITS)
}
