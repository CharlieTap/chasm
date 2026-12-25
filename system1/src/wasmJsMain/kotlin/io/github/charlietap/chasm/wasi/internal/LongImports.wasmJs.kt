package io.github.charlietap.chasm.wasi.internal

import kotlin.js.js

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long) -> Int,
): Unit = js(
    "{ target[name] = function (a, b) { try { guard.check(); return call(a, b); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c) { try { guard.check(); return call(a, b, c); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Long) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c) { try { guard.check(); return call(a, b, c); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Long, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d) { try { guard.check(); return call(a, b, c, d); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Long, Int, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d) { try { guard.check(); return call(a, b, c, d); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Long, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d, e) { " +
        "try { guard.check(); return call(a, b, c, d, e); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Long, Long, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d, e, f, g) { " +
        "try { guard.check(); return call(a, b, c, d, e, f, g); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal actual fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Int, Long, Long, Int, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d, e, f, g, h, i) { " +
        "try { guard.check(); return call(a, b, c, d, e, f, g, h, i); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)
