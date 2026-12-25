package io.github.charlietap.chasm.wasi.internal

import kotlin.js.JsAny
import kotlin.js.js

internal external interface ImportObject : JsAny

internal fun newImportObject(): ImportObject = js("({})")

internal fun namedImports(functions: ImportObject): JsAny = js("({ wasi_snapshot_preview1: functions })")

internal fun register(
    target: ImportObject,
    name: String,
    callee: JsAny,
): Unit = js("{ target[name] = callee; }")

internal fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: () -> Int,
): Unit = js(
    "{ target[name] = function () { try { guard.check(); return call(); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int) -> Int,
): Unit = js(
    "{ target[name] = function (a) { try { guard.check(); return call(a); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b) { try { guard.check(); return call(a, b); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c) { try { guard.check(); return call(a, b, c); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d) { try { guard.check(); return call(a, b, c, d); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d, e) { " +
        "try { guard.check(); return call(a, b, c, d, e); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Int, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d, e, f) { " +
        "try { guard.check(); return call(a, b, c, d, e, f); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)

internal fun register(
    target: ImportObject,
    guard: MemoryGuard,
    name: String,
    call: (Int, Int, Int, Int, Int, Int, Int) -> Int,
): Unit = js(
    "{ target[name] = function (a, b, c, d, e, f, g) { " +
        "try { guard.check(); return call(a, b, c, d, e, f, g); } " +
        "catch (error) { guard.failure = error; guard.memory = null; guard.stop(); } }; }",
)
