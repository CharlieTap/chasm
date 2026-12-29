package io.github.charlietap.chasm.bindgen

import kotlin.js.JsAny

private val longIsBigInt = jsTypeOf(0L.asDynamic()) == "bigint"

internal actual fun getLong(
    values: JsAny,
    index: Int,
): Long {

    val value = values.asDynamic()[index]

    return if (longIsBigInt) {
        value.unsafeCast<Long>()
    } else {
        value.toString().unsafeCast<String>().toLong()
    }
}

internal actual fun setLong(
    values: JsAny,
    index: Int,
    value: Long,
) {
    values.asDynamic()[index] = if (longIsBigInt) {
        value
    } else {
        js("BigInt")(value.toString())
    }
}

internal actual fun getReference(
    values: JsAny,
    index: Int,
): Any? {
    return values.asDynamic()[index].unsafeCast<Any?>()
}

internal actual fun setReference(
    values: JsAny,
    index: Int,
    value: Any?,
) {
    values.asDynamic()[index] = value
}

internal actual fun copyOut(
    view: JsAny,
    pointer: Int,
    destination: ByteArray,
    offset: Int,
    length: Int,
) {
    destination.asDynamic().set(js("new Int8Array(view.buffer, pointer >>> 0, length)"), offset)
}

internal actual fun copyIn(
    view: JsAny,
    pointer: Int,
    source: ByteArray,
    offset: Int,
    length: Int,
) {
    js("new Int8Array(view.buffer, pointer >>> 0, length)").set(source.asDynamic().subarray(offset, offset + length))
}
