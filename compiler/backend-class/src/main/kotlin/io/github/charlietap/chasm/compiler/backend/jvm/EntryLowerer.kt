package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.ArgumentPassing
import io.github.charlietap.chasm.compiler.backend.abi.CALL_STACK_EXHAUSTED
import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.ENTRY_CALL_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.EntryShape
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.GUEST_HEAP_EXHAUSTED
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_ENTRY
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RESULT_REFERENCES
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.descriptorWords
import io.github.charlietap.chasm.compiler.backend.jvm.abi.STACK_OVERFLOW
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.jvm.lower.labelTable
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassBuilder
import io.github.charlietap.klaas.CodeEmitter
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.FrameType
import io.github.charlietap.klaas.FrameTypes
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.LocalKind
import io.github.charlietap.klaas.MemberAccess

internal interface SignatureLowerer {

    fun lower(
        klaas: Klaas,
        symbols: ClassSymbols,
        signature: String,
        typed: MethodRef,
    ): ByteArray
}

internal class SignatureClassLowerer : SignatureLowerer {

    override fun lower(
        klaas: Klaas,
        symbols: ClassSymbols,
        signature: String,
        typed: MethodRef,
    ): ByteArray {

        val klass = klaas.beginClass(symbols.classType(signature), symbols.classType(OBJECT_ENTRY), access = ClassAccess.PackageAbstract)

        klass.constructor(MethodRef(signature, "<init>", emptyList(), "V"), symbols, MemberAccess.Package) {
            load(LocalKind.Reference, 0)
            initializeThis(OBJECT_ENTRY_CONSTRUCTOR)
            returnVoid()
        }
        klass.addAbstractMethod(symbols.method(typed.copy(owner = signature)))

        return klass.finish()
    }
}

internal interface EntryLowerer {

    fun lower(
        klaas: Klaas,
        symbols: ClassSymbols,
        module: ClassModuleContext,
        entry: String,
        methods: List<MethodRef>,
        shape: EntryShape,
        signature: String?,
    ): ByteArray
}

internal class EntryClassLowerer : EntryLowerer {

    override fun lower(
        klaas: Klaas,
        symbols: ClassSymbols,
        module: ClassModuleContext,
        entry: String,
        methods: List<MethodRef>,
        shape: EntryShape,
        signature: String?,
    ): ByteArray {

        val grouped = methods.size > 1
        val bindingField = RuntimeField(entry, BINDING_FIELD, module.bindingType)
        val idField = RuntimeField(entry, ID_FIELD, "I")
        val call = EntryCall(entry, bindingField, idField, methods, shape)
        val superclass = signature ?: OBJECT_ENTRY
        val klass = klaas.beginClass(symbols.classType(entry), symbols.classType(superclass), access = ClassAccess.PackageFinal)
        klass.addInstanceField(symbols.field(bindingField), MemberAccess.Private.final())
        if (grouped) {
            klass.addInstanceField(symbols.field(idField), MemberAccess.Private.final())
        }

        val constructorParameters = if (grouped) listOf(module.bindingType, "I") else listOf(module.bindingType)
        klass.constructor(MethodRef(entry, "<init>", constructorParameters, "V"), symbols, MemberAccess.Package) {
            load(LocalKind.Reference, 0)
            initializeThis(MethodRef(superclass, "<init>", emptyList(), "V"))
            load(LocalKind.Reference, 0)
            load(LocalKind.Reference, 1)
            putField(bindingField)
            if (grouped) {
                load(LocalKind.Reference, 0)
                load(LocalKind.Int, 2)
                putField(idField)
            }
            returnVoid()
        }

        if (signature != null) {
            val typed = shape.typedCall(signature)
            klass.instanceMethod(typed.copy(owner = entry), symbols) {
                load(LocalKind.Reference, 0)
                getField(bindingField)
                var local = 1
                typed.parameters.forEach { descriptor ->
                    load(localKind(descriptor), local)
                    local += descriptorWords(descriptor)
                }
                call.invokeFunction(this, emptyList(), listOf(module.bindingType) + typed.parameters)
                returnResult(typed.returns)
            }
        }

        klass.instanceMethod(ENTRY_CALL_OBJECTS.copy(owner = entry), symbols) { code ->
            guarded {
                call.emitCallObjects(this, code)
            }
        }

        return klass.finish()
    }
}

private const val BINDING_FIELD = "binding"

private const val ID_FIELD = "id"

private const val CONTEXT_LOCAL = 1

private const val VALUES_LOCAL = 2

private const val REFERENCES_LOCAL = 3

private const val DEPTH_LOCAL = 4

private const val RESULT_LOCAL = 5

private const val RESULT_REFERENCES_LOCAL = 6

private const val OUT_OF_MEMORY = "Ljava/lang/OutOfMemoryError;"

private const val VALUES_TYPE = "[J"

private const val REFERENCES_TYPE = "[Ljava/lang/Object;"

private val OBJECT_ENTRY_CONSTRUCTOR = MethodRef(OBJECT_ENTRY, "<init>", emptyList(), "V")

private class EntryCall(
    private val entry: String,
    private val bindingField: RuntimeField,
    private val idField: RuntimeField,
    private val methods: List<MethodRef>,
    private val shape: EntryShape,
) {

    fun invokeFunction(
        emit: Emitter,
        below: List<String>,
        arguments: List<String>,
    ) {

        val first = methods.first()
        if (methods.size == 1) {
            emit.invokeStatic(first)
            return
        }

        val atCall = emit.stackTypes(below + arguments)
        val afterCall = emit.stackTypes(if (first.returns == "V") below else below + first.returns)
        val done = emit.label()
        val cases = labelTable(methods.size) { emit.label() }
        emit.load(LocalKind.Reference, 0)
        emit.getField(idField)
        emit.tableSwitch(0, cases[cases.size - 1], cases)
        methods.forEachIndexed { index, method ->
            emit.place(cases[index], atCall)
            emit.invokeStatic(method)
            if (index < methods.lastIndex) {
                emit.goto(done)
            }
        }
        emit.place(done, afterCall)
    }

    fun emitCallObjects(
        emit: Emitter,
        code: CodeEmitter,
    ) {

        val result = shape.returns
        val below = when (result) {
            OBJECT_TYPE -> resultSlot(emit, REFERENCES_LOCAL, REFERENCES_TYPE)
            "I", "F", "D", "J" -> resultSlot(emit, VALUES_LOCAL, VALUES_TYPE)
            else -> emptyList()
        }

        emit.load(LocalKind.Reference, 0)
        emit.getField(bindingField)
        emit.load(LocalKind.Reference, CONTEXT_LOCAL)
        emit.load(LocalKind.Int, DEPTH_LOCAL)
        val pushed = pushArguments(emit)
        invokeFunction(emit, below, listOf(bindingField.descriptor, ENTRY_CALL_OBJECTS.parameters.first(), "I") + pushed)

        when (result) {
            "V" -> Unit
            OBJECT_TYPE -> emit.insn(Instruction.ArrayStoreReference)
            VALUES_TYPE -> storeResults(emit, code)
            else -> {
                emit.encode(result)
                emit.insn(Instruction.ArrayStoreLong)
            }
        }
        emit.returnVoid()
    }

    private fun resultSlot(
        emit: Emitter,
        array: Int,
        type: String,
    ): List<String> {
        emit.load(LocalKind.Reference, array)
        emit.int(0)
        return listOf(type, "I")
    }

    private fun pushArguments(emit: Emitter): List<String> {

        if (shape.passing != ArgumentPassing.Direct) {
            emit.load(LocalKind.Reference, VALUES_LOCAL)
            if (shape.passing == ArgumentPassing.ValueAndReferenceArrays) {
                emit.load(LocalKind.Reference, REFERENCES_LOCAL)
                return listOf(VALUES_TYPE, REFERENCES_TYPE)
            }
            return listOf(VALUES_TYPE)
        }

        shape.arguments.forEachIndexed { index, descriptor ->
            if (descriptor == OBJECT_TYPE) {
                emit.load(LocalKind.Reference, REFERENCES_LOCAL)
                emit.int(index)
                emit.insn(Instruction.ArrayLoadReference)
            } else {
                emit.load(LocalKind.Reference, VALUES_LOCAL)
                emit.int(index)
                emit.insn(Instruction.ArrayLoadLong)
                emit.decode(descriptor)
            }
        }
        return shape.arguments
    }

    private fun storeResults(
        emit: Emitter,
        code: CodeEmitter,
    ) {

        val referenceResults = shape.referenceResults
        val noResults = emit.label()
        emit.store(LocalKind.Reference, RESULT_LOCAL)
        emit.load(LocalKind.Reference, RESULT_LOCAL)
        emit.branch(Condition.Null, noResults)

        if (true in referenceResults) {
            emit.load(LocalKind.Reference, CONTEXT_LOCAL)
            emit.int(referenceResults.size)
            emit.invokeStatic(RESULT_REFERENCES)
            emit.store(LocalKind.Reference, RESULT_REFERENCES_LOCAL)
        }

        referenceResults.forEachIndexed { index, isReference ->
            val copy = if (isReference) REFERENCE_RESULT else NUMBER_RESULT
            emit.load(LocalKind.Reference, copy.targetLocal)
            emit.int(index)
            emit.load(LocalKind.Reference, copy.sourceLocal)
            emit.int(index)
            emit.insn(copy.load)
            emit.insn(copy.store)
        }
        emit.place(noResults, code.locals(emit.stackTypes(listOf(entry) + ENTRY_CALL_OBJECTS.parameters + VALUES_TYPE)))
    }
}

private class ResultCopy(
    val targetLocal: Int,
    val sourceLocal: Int,
    val load: Instruction,
    val store: Instruction,
)

private val REFERENCE_RESULT = ResultCopy(REFERENCES_LOCAL, RESULT_REFERENCES_LOCAL, Instruction.ArrayLoadReference, Instruction.ArrayStoreReference)

private val NUMBER_RESULT = ResultCopy(VALUES_LOCAL, RESULT_LOCAL, Instruction.ArrayLoadLong, Instruction.ArrayStoreLong)

private fun Emitter.stackTypes(descriptors: List<String>): FrameTypes {
    val types = FrameTypes()
    descriptors.forEach { descriptor ->
        types.add(
            when (descriptor) {
                "I", "Z", "B", "C", "S" -> FrameType.Int
                "J" -> FrameType.Long
                "F" -> FrameType.Float
                "D" -> FrameType.Double
                else -> frameType(descriptor)
            },
        )
    }
    return types
}

private fun Emitter.decode(
    descriptor: String,
) {
    when (descriptor) {
        "I" -> insn(Instruction.LongToInt)
        "F" -> {
            insn(Instruction.LongToInt)
            invokeStatic(INT_BITS_TO_FLOAT)
        }
        "D" -> invokeStatic(LONG_BITS_TO_DOUBLE)
    }
}

private fun Emitter.encode(
    descriptor: String,
) {
    when (descriptor) {
        "I" -> insn(Instruction.IntToLong)
        "F" -> {
            invokeStatic(FLOAT_TO_RAW_INT_BITS)
            insn(Instruction.IntToLong)
        }
        "D" -> invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
    }
}

private inline fun Emitter.guarded(
    body: Emitter.() -> Unit,
) {

    val start = label()
    val end = label()
    val overflow = label()
    val exhausted = label()
    tryCatch(start, end, overflow, STACK_OVERFLOW)
    tryCatch(start, end, exhausted, OUT_OF_MEMORY)

    placeWithoutFrame(start)
    body()
    placeWithoutFrame(end)

    place(overflow, frameType(STACK_OVERFLOW))
    rethrowAsTrap(CALL_STACK_EXHAUSTED)
    place(exhausted, frameType(OUT_OF_MEMORY))
    rethrowAsTrap(GUEST_HEAP_EXHAUSTED)
}

private fun Emitter.rethrowAsTrap(trap: MethodRef) {
    insn(Instruction.Pop)
    invokeStatic(trap)
    insn(Instruction.Pop)
    insn(Instruction.PushNull)
    throwValue()
}

private fun localKind(
    descriptor: String,
) = when (descriptor) {
    "I" -> LocalKind.Int
    "F" -> LocalKind.Float
    "D" -> LocalKind.Double
    "J" -> LocalKind.Long
    else -> LocalKind.Reference
}

private fun Emitter.returnResult(
    descriptor: String,
) {
    if (descriptor == "V") {
        returnVoid()
    } else {
        returnValue(localKind(descriptor))
    }
}

internal inline fun ClassBuilder.method(
    method: MethodRef,
    symbols: ClassSymbols,
    access: MemberAccess = MemberAccess.Public,
    body: Emitter.(CodeEmitter) -> Unit,
) {
    val code = beginStaticMethod(symbols.method(method), access)
    Emitter(code, symbols, code.parameters).body(code)
    code.finish()
}

internal inline fun ClassBuilder.instanceMethod(
    method: MethodRef,
    symbols: ClassSymbols,
    access: MemberAccess = MemberAccess.Public,
    body: Emitter.(CodeEmitter) -> Unit,
) {
    val code = beginInstanceMethod(symbols.method(method), access)
    Emitter(code, symbols, code.parameters).body(code)
    code.finish()
}

internal inline fun ClassBuilder.constructor(
    method: MethodRef,
    symbols: ClassSymbols,
    access: MemberAccess = MemberAccess.Public,
    body: Emitter.(CodeEmitter) -> Unit,
) {
    val code = beginConstructor(symbols.method(method), access)
    Emitter(code, symbols, code.parameters).body(code)
    code.finish()
}

internal inline fun ClassBuilder.staticInitializer(
    symbols: ClassSymbols,
    body: Emitter.(CodeEmitter) -> Unit,
) {
    val code = beginStaticInitializer()
    Emitter(code, symbols, code.parameters).body(code)
    code.finish()
}
