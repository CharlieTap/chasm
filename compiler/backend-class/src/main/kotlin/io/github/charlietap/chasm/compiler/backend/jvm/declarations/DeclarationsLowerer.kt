package io.github.charlietap.chasm.compiler.backend.jvm.declarations

import io.github.charlietap.chasm.compiler.backend.abi.DECLARATIONS_BUILDER_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.analysis.declarations.BuilderCall
import io.github.charlietap.chasm.compiler.backend.jvm.ClassSymbols
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOutput
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_FANOUT
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.jvm.method
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.LocalKind
import io.github.charlietap.klaas.MemberAccess

internal const val DECLARE = "declare"

internal interface DeclarationsLowerer {

    fun lower(
        calls: List<BuilderCall>,
        names: GeneratedClassNames,
        output: JvmOutput,
    ): List<String>
}

internal class DeclareClassesLowerer : DeclarationsLowerer {

    override fun lower(
        calls: List<BuilderCall>,
        names: GeneratedClassNames,
        output: JvmOutput,
    ): List<String> {

        val klaas = Klaas { classFileVersion = CLASS_FILE_VERSION }
        val symbols = ClassSymbols()
        var classes = 0

        fun nextClass(): String = names.declare(classes++)

        var level = batchCallsByBytecodeBudget(calls).map { chunk ->
            val owner = nextClass()
            output.classFile(internalName(owner), declareClass(klaas, symbols, owner) { chunk.forEach { call -> call(call) } })
            owner
        }
        while (level.size > MAX_FANOUT) {
            level = level.chunked(MAX_FANOUT).map { members ->
                val owner = nextClass()
                output.classFile(internalName(owner), declareClass(klaas, symbols, owner) { declareAll(members) })
                owner
            }
        }
        return level.map(::internalName)
    }
}

private fun Emitter.declareAll(
    classes: List<String>,
) {
    classes.forEach { owner ->
        load(LocalKind.Reference, 0)
        invokeStatic(declareMethod(owner))
    }
}

private fun batchCallsByBytecodeBudget(
    calls: List<BuilderCall>,
): List<List<BuilderCall>> {
    val chunks = ArrayList<List<BuilderCall>>()
    var current = ArrayList<BuilderCall>()
    var bytes = RETURN_OPCODE_BYTES
    calls.forEach { call ->
        val size = maxCallBytecodeBytes(call)
        if (current.isNotEmpty() && bytes + size > MAX_DECLARE_BYTES) {
            chunks += current
            current = ArrayList()
            bytes = RETURN_OPCODE_BYTES
        }
        current += call
        bytes += size
    }
    if (current.isNotEmpty()) chunks += current
    return chunks
}

private inline fun declareClass(
    klaas: Klaas,
    symbols: ClassSymbols,
    owner: String,
    body: Emitter.() -> Unit,
): ByteArray {
    val klass = klaas.beginClass(symbols.classType(owner), access = ClassAccess.PackageFinal)
    klass.method(declareMethod(owner), symbols, MemberAccess.Package) {
        body()
        returnVoid()
    }
    return klass.finish()
}

private fun declareMethod(owner: String): MethodRef {
    return MethodRef(owner, DECLARE, listOf(DECLARATIONS_BUILDER_TYPE), "V")
}

private fun Emitter.call(
    call: BuilderCall,
) {
    load(LocalKind.Reference, 0)
    val parameters = ArrayList<String>(call.arguments.size)
    call.arguments.forEach { argument ->
        when (argument) {
            is Int -> {
                int(argument)
                parameters += "I"
            }
            is Long -> {
                long(argument)
                parameters += "J"
            }
            is Boolean -> {
                int(if (argument) 1 else 0)
                parameters += "Z"
            }
            is String -> {
                string(argument)
                parameters += "Ljava/lang/String;"
            }
            else -> throw IllegalArgumentException("a builder call cannot take $argument")
        }
    }
    invokeVirtual(MethodRef(DECLARATIONS_BUILDER_TYPE, call.methodName, parameters, "V"))
}

private fun maxCallBytecodeBytes(
    call: BuilderCall,
): Int = 1 + call.arguments.size * 3 + 3

private const val RETURN_OPCODE_BYTES = 1

internal const val MAX_DECLARE_BYTES = 6_000
