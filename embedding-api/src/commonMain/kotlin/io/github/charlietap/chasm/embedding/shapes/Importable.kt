package io.github.charlietap.chasm.embedding.shapes

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.embedding.engine.Engine
import io.github.charlietap.chasm.embedding.error.InvocationError
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.ValueType

sealed class Importable(
    @PublishedApi internal val engine: Engine,
    @PublishedApi internal val payload: Any,
) {

    override fun equals(other: Any?): Boolean {
        return other is Importable && other.engine === engine && other.payload == payload
    }

    override fun hashCode(): Int {
        return payload.hashCode()
    }
}

class Function internal constructor(
    engine: Engine,
    payload: Any,
    val type: FunctionType,
    internal val call: Any?,
) : Importable(engine, payload) {

    private val usesVectors = type.params.types.any { value -> value is ValueType.Vector } ||
        type.results.types.any { value -> value is ValueType.Vector }

    operator fun invoke(arguments: List<ExecutionValue> = emptyList()): ChasmResult<List<ExecutionValue>, InvocationError> {

        val call = boundCall()
        val parameters = type.params.types
        val results = type.results.types
        require(arguments.size == parameters.size) { "the function takes ${parameters.size} arguments but ${arguments.size} were given" }

        val slots = maxOf(parameters.size, results.size)
        val words = LongArray(slots)
        val references = arrayOfNulls<Any>(slots)
        for (index in parameters.indices) {
            writeArgument(parameters[index], index, arguments[index], words, references)
        }

        return when (val outcome = engine.invoke(call, words, references)) {
            is ChasmResult.Success -> {
                val values = results.mapIndexed { index, result -> readResult(result, index, words, references) }
                ChasmResult.Success(values)
            }
            is ChasmResult.Error -> outcome
        }
    }

    fun unboxed(): UnboxedCall {
        return UnboxedCall(engine, boundCall(), type.params.types, type.results.types)
    }

    private fun boundCall(): Any {

        val call = checkNotNull(call) {
            "the function belongs to no instance; get one to call with function(instance, name) or function(instance, reference)"
        }
        require(!usesVectors) { "the function uses v128, which cannot be called from the host" }

        return call
    }
}

class Memory internal constructor(
    engine: Engine,
    payload: Any,
    val type: MemoryType,
) : Importable(engine, payload)

class Global internal constructor(
    engine: Engine,
    payload: Any,
    val type: GlobalType,
) : Importable(engine, payload)

class Table internal constructor(
    engine: Engine,
    payload: Any,
    val type: TableType,
) : Importable(engine, payload)

class Tag internal constructor(
    engine: Engine,
    payload: Any,
    val type: TagType,
) : Importable(engine, payload)

data class Import(
    val moduleName: String,
    val entityName: String,
    val value: Importable,
)

data class Export(
    val name: String,
    val value: Importable,
)

@InternalChasmApi
fun _function(
    engine: Engine,
    payload: Any,
    type: FunctionType,
    call: Any?,
): Function {
    return Function(engine, payload, type, call)
}

@InternalChasmApi
fun _memory(
    engine: Engine,
    payload: Any,
    type: MemoryType,
): Memory {
    return Memory(engine, payload, type)
}

@InternalChasmApi
fun _global(
    engine: Engine,
    payload: Any,
    type: GlobalType,
): Global {
    return Global(engine, payload, type)
}

@InternalChasmApi
fun _table(
    engine: Engine,
    payload: Any,
    type: TableType,
): Table {
    return Table(engine, payload, type)
}

@InternalChasmApi
fun _tag(
    engine: Engine,
    payload: Any,
    type: TagType,
): Tag {
    return Tag(engine, payload, type)
}

@InternalChasmApi
inline fun Importable._engine(): Engine {
    return engine
}

@InternalChasmApi
inline fun Importable._payload(): Any {
    return payload
}
