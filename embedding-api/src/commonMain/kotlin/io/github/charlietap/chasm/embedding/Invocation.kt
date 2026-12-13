package io.github.charlietap.chasm.embedding

import io.github.charlietap.chasm.embedding.shapes.Exports
import io.github.charlietap.chasm.embedding.shapes.Function
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.reference.FunctionReference

fun exports(instance: Instance): Exports {
    return instance.engine.exports(instance)
}

fun function(
    instance: Instance,
    name: String,
): Function {
    return requireNotNull(exports(instance).function(name)) { "the instance exports no function named $name" }
}

fun function(
    instance: Instance,
    reference: FunctionReference,
): Function {
    return instance.engine.function(instance, reference)
}
