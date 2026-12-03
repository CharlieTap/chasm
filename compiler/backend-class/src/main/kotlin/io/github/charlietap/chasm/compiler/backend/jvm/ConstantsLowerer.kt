package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.instruction.NumericInstruction
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.ast.instruction.VariableInstruction
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.GlobalIndex
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.compiler.backend.abi.CHECK_ARRAY_LENGTH_WITHIN
import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.abi.GLOBAL_VALUE
import io.github.charlietap.chasm.compiler.backend.abi.GUEST_HEAP_EXHAUSTED
import io.github.charlietap.chasm.compiler.backend.abi.I31
import io.github.charlietap.chasm.compiler.backend.abi.I31_CONSTRUCTOR
import io.github.charlietap.chasm.compiler.backend.abi.I31_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.INSTALLATION_CHARGE_ALLOCATION
import io.github.charlietap.chasm.compiler.backend.abi.INSTALLATION_CHARGE_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.REFERENCE_GLOBAL_VALUE
import io.github.charlietap.chasm.compiler.backend.abi.REFERENCE_SEGMENT_ELEMENTS
import io.github.charlietap.chasm.compiler.backend.abi.REFERENCE_TABLE_ELEMENTS
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.analysis.gc.LaneKind
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.INITIALIZE_CONSTANTS
import io.github.charlietap.chasm.compiler.backend.jvm.gc.StorageElement
import io.github.charlietap.chasm.compiler.backend.jvm.gc.allocateStruct
import io.github.charlietap.chasm.compiler.backend.jvm.gc.putField
import io.github.charlietap.chasm.compiler.backend.jvm.gc.storageElement
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.module.bindingDescriptor
import io.github.charlietap.chasm.runtime.execution.I31_BYTES
import io.github.charlietap.chasm.runtime.execution.arrayBytes
import io.github.charlietap.chasm.runtime.execution.maximumArrayLength
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.LocalKind
import io.github.charlietap.klaas.MemberAccess
import io.github.charlietap.chasm.ast.instruction.Instruction as WasmInstruction

internal interface ConstantsLowerer {

    fun lower(
        lowering: ClassTypeContext,
        module: Module,
        output: JvmOutput,
    )
}

internal class ConstantsClassLowerer : ConstantsLowerer {

    override fun lower(
        lowering: ClassTypeContext,
        module: Module,
        output: JvmOutput,
    ) {

        val expressions = lowering.constants
        if (!expressions.needed) {
            return
        }

        val owner = lowering.names.constants()
        val writer = ConstantsWriter(lowering, owner)
        val importedGlobals = module.imports.count { import -> import.descriptor is Import.Descriptor.Global }
        val importedTables = module.imports.count { import -> import.descriptor is Import.Descriptor.Table }

        expressions.globals.forEach { defined ->
            writer.global(importedGlobals + defined, module.globals[defined].initExpression)
        }
        expressions.tables.forEach { defined ->
            writer.table(importedTables + defined, module.tables[defined].initExpression)
        }
        expressions.elements.forEach { index ->
            writer.element(index, module.elementSegments[index].initExpressions)
        }

        output.classFile(internalName(owner), writer.write())
    }
}

private class ConstantsWriter(
    private val lowering: ClassTypeContext,
    private val owner: String,
) {

    private val symbols = ClassSymbols()
    private val klass = Klaas { classFileVersion = CLASS_FILE_VERSION }.beginClass(symbols.classType(owner), access = ClassAccess.PublicFinal)
    private val initializers = ArrayList<MethodRef>()
    private val initializerParameters = listOf(CODE_INSTALLATION, lowering.bindingType)
    private val chunkParameters = listOf(CODE_INSTALLATION, lowering.bindingType, OBJECT_ARRAY)

    fun global(
        global: Int,
        expression: Expression,
    ) {
        initializer("global$global") {
            Evaluator(this).evaluate(expression)
            pushResource(Resource.ReferenceGlobal(global))
            load(LocalKind.Reference, FIRST_SLOT)
            putField(REFERENCE_GLOBAL_VALUE)
        }
    }

    fun table(
        table: Int,
        expression: Expression,
    ) {
        initializer("table$table") {
            Evaluator(this).evaluate(expression)
            pushResource(Resource.ReferenceTable(table))
            getField(REFERENCE_TABLE_ELEMENTS)
            load(LocalKind.Reference, FIRST_SLOT)
            invokeStatic(StorageElement.REFERENCE.wholeFill)
        }
    }

    fun element(
        element: Int,
        expressions: List<Expression>,
    ) {

        val chunks = expressions.chunked(EXPRESSIONS_PER_METHOD).mapIndexed { chunk, members ->
            val method = MethodRef(owner, "element${element}_$chunk", chunkParameters, "V")
            method(method) {
                members.forEachIndexed { offset, expression ->
                    Evaluator(this).evaluate(expression)
                    load(LocalKind.Reference, SEGMENT_LOCAL)
                    int(chunk * EXPRESSIONS_PER_METHOD + offset)
                    load(LocalKind.Reference, FIRST_SLOT)
                    insn(Instruction.ArrayStoreReference)
                }
            }
            method
        }

        initializer("element$element") {
            int(expressions.size)
            newObjectArray()
            store(LocalKind.Reference, SEGMENT_LOCAL)
            chunks.forEach { chunk ->
                load(LocalKind.Reference, INSTALLATION_LOCAL)
                load(LocalKind.Reference, BINDING_LOCAL)
                load(LocalKind.Reference, SEGMENT_LOCAL)
                invokeStatic(chunk)
            }
            pushResource(Resource.ReferenceSegment(element))
            load(LocalKind.Reference, SEGMENT_LOCAL)
            putField(REFERENCE_SEGMENT_ELEMENTS)
        }
    }

    fun write(): ByteArray {

        val groups = initializers.chunked(EXPRESSIONS_PER_METHOD).mapIndexed { group, members ->
            val method = MethodRef(owner, "initialize$group", initializerParameters, "V")
            method(method) {
                members.forEach { initializer -> invokeInitializer(initializer) }
            }
            method
        }
        method(MethodRef(owner, INITIALIZE_CONSTANTS, initializerParameters, "V"), MemberAccess.Public) {
            groups.forEach { group -> invokeInitializer(group) }
        }

        return klass.finish()
    }

    private inline fun initializer(
        name: String,
        body: Emitter.() -> Unit,
    ) {
        val method = MethodRef(owner, name, initializerParameters, "V")
        method(method, body = body)
        initializers += method
    }

    private inline fun method(
        method: MethodRef,
        access: MemberAccess = MemberAccess.Private,
        body: Emitter.() -> Unit,
    ) {
        klass.method(method, symbols, access) {
            body()
            returnVoid()
        }
    }

    private fun Emitter.invokeInitializer(initializer: MethodRef) {
        load(LocalKind.Reference, INSTALLATION_LOCAL)
        load(LocalKind.Reference, BINDING_LOCAL)
        invokeStatic(initializer)
    }

    fun Emitter.pushResource(resource: Resource) {
        loadInstalled(resource, bindingDescriptor(resource), INSTALLATION_LOCAL)
    }

    private inner class Evaluator(
        private val emit: Emitter,
    ) {

        private val stackKinds = ArrayList<StackValueKind>()

        fun evaluate(expression: Expression) {
            expression.instructions.forEach(::instruction)
        }

        private fun instruction(instruction: WasmInstruction) {
            when (instruction) {
                is NumericInstruction.I32Const -> push(StackValueKind.NARROW) { emit.int(instruction.value) }
                is NumericInstruction.I64Const -> push(StackValueKind.WIDE) { emit.long(instruction.value) }
                is NumericInstruction.F32Const -> push(StackValueKind.NARROW) { emit.int(instruction.bits) }
                is NumericInstruction.F64Const -> push(StackValueKind.WIDE) { emit.long(instruction.bits) }
                NumericInstruction.I32Add -> binary(Instruction.AddInt)
                NumericInstruction.I32Sub -> binary(Instruction.SubInt)
                NumericInstruction.I32Mul -> binary(Instruction.MulInt)
                NumericInstruction.I64Add -> binary(Instruction.AddLong)
                NumericInstruction.I64Sub -> binary(Instruction.SubLong)
                NumericInstruction.I64Mul -> binary(Instruction.MulLong)
                is ReferenceInstruction.RefNull -> push(StackValueKind.OBJECT) { emit.insn(Instruction.PushNull) }
                is ReferenceInstruction.RefFunc -> push(StackValueKind.OBJECT) {
                    emit.pushResource(Resource.FunctionObject(instruction.funcIdx.idx.toInt()))
                }
                is VariableInstruction.GlobalGet -> globalGet(instruction.globalIdx.idx.toInt())
                is AggregateInstruction.StructNew -> structNew(instruction.typeIndex.idx.toInt(), withFields = true)
                is AggregateInstruction.StructNewDefault -> structNew(instruction.typeIndex.idx.toInt(), withFields = false)
                is AggregateInstruction.ArrayNew -> arrayNew(instruction.typeIndex.idx.toInt())
                is AggregateInstruction.ArrayNewDefault -> arrayNewDefault(instruction.typeIndex.idx.toInt())
                is AggregateInstruction.ArrayNewFixed -> arrayNewFixed(instruction.typeIndex.idx.toInt(), instruction.size.toInt())
                AggregateInstruction.RefI31 -> refI31()
                AggregateInstruction.AnyConvertExtern, AggregateInstruction.ExternConvertAny -> Unit
                else -> error("$instruction is not a managed constant expression")
            }
        }

        private fun globalGet(global: Int) {

            val type = lowering.declarations.globalType(GlobalIndex(global))
            if (type is ValueType.Reference) {
                push(StackValueKind.OBJECT) {
                    emit.pushResource(Resource.ReferenceGlobal(global))
                    emit.getField(REFERENCE_GLOBAL_VALUE)
                }
                return
            }

            val number = (type as ValueType.Number).numberType
            val kind = if (number == NumberType.I32 || number == NumberType.F32) StackValueKind.NARROW else StackValueKind.WIDE
            push(kind) {
                emit.pushResource(Resource.Global(global))
                emit.getField(GLOBAL_VALUE)
                if (kind == StackValueKind.NARROW) {
                    emit.insn(Instruction.LongToInt)
                }
            }
        }

        private fun structNew(
            type: Int,
            withFields: Boolean,
        ) {

            val storage = lowering.storagePlans.struct(type)
            val first = stackKinds.size - if (withFields) storage.fields.size else 0

            chargeAllocation(lowering.structSizes.bytes(storage).toLong())
            emit.allocateStruct(storage) {
                emit.pushResource(Resource.Rtt(type))
            }
            if (withFields) {
                storage.fields.forEachIndexed { index, field ->
                    val valueSlot = slot(first + index)
                    val load = when {
                        field.lanes.size == 2 -> LocalKind.Long
                        field.lanes.single().kind == LaneKind.REFERENCE -> LocalKind.Reference
                        else -> LocalKind.Int
                    }
                    emit.insn(Instruction.Dup)
                    emit.putField(lowering.storagePlans, storage, field, valueSlot) {
                        emit.load(load, valueSlot)
                    }
                }
            }

            replace(first)
        }

        private fun arrayNew(type: Int) {

            val element = arrayElement(type)
            val first = stackKinds.size - 2

            newElements(type, element, slot(first + 1))
            emit.insn(Instruction.Dup)
            pushElement(element, slot(first))
            emit.invokeStatic(element.wholeFill)

            wrapArray(type, element, first)
        }

        private fun arrayNewDefault(type: Int) {

            val element = arrayElement(type)
            val first = stackKinds.size - 1

            newElements(type, element, slot(first))
            wrapArray(type, element, first)
        }

        private fun arrayNewFixed(
            type: Int,
            size: Int,
        ) {

            val element = arrayElement(type)
            val first = stackKinds.size - size

            chargeAllocation(arrayBytes(size, lowering.storagePlans.array(type).elementShift))
            emit.int(size)
            element.newArray(emit)
            for (index in 0 until size) {
                emit.insn(Instruction.Dup)
                emit.int(index)
                pushElement(element, slot(first + index))
                emit.insn(element.store)
            }

            wrapArray(type, element, first)
        }

        private fun chargeAllocation(bytes: Long) {

            val limit = lowering.gcHeapLimit ?: return

            if (bytes > limit) {
                emit.invokeStatic(GUEST_HEAP_EXHAUSTED)
                emit.insn(Instruction.Pop)
                return
            }

            emit.load(LocalKind.Reference, INSTALLATION_LOCAL)
            emit.long(bytes)
            emit.invokeVirtual(INSTALLATION_CHARGE_ALLOCATION)
        }

        private fun newElements(
            type: Int,
            element: StorageElement,
            lengthSlot: Int,
        ) {

            val shift = lowering.storagePlans.array(type).elementShift
            val limit = lowering.gcHeapLimit

            emit.load(LocalKind.Int, lengthSlot)
            emit.int(maximumArrayLength(shift, limit))
            emit.invokeStatic(CHECK_ARRAY_LENGTH_WITHIN)
            emit.insn(Instruction.Pop)

            if (limit != null) {
                emit.load(LocalKind.Reference, INSTALLATION_LOCAL)
                emit.load(LocalKind.Int, lengthSlot)
                emit.int(shift)
                emit.invokeVirtual(INSTALLATION_CHARGE_ARRAY)
            }

            emit.load(LocalKind.Int, lengthSlot)
            element.newArray(emit)
        }

        private fun wrapArray(
            type: Int,
            element: StorageElement,
            first: Int,
        ) {

            val className = lowering.storagePlans.array(type).className
            emit.store(LocalKind.Reference, slot(first))

            emit.new(className)
            emit.insn(Instruction.Dup)
            emit.pushResource(Resource.Rtt(type))
            emit.load(LocalKind.Reference, slot(first))
            emit.invokeSpecial(MethodRef(className, "<init>", listOf(RTT_TYPE, element.kind.arrayDescriptor), "V"))

            replace(first)
        }

        private fun refI31() {

            val first = stackKinds.size - 1

            if (lowering.gcHeapLimit == null) {
                emit.load(LocalKind.Int, slot(first))
                emit.invokeStatic(I31)
            } else {
                chargeAllocation(I31_BYTES)
                emit.new(I31_REFERENCE)
                emit.insn(Instruction.Dup)
                emit.load(LocalKind.Int, slot(first))
                emit.invokeSpecial(I31_CONSTRUCTOR)
            }

            replace(first)
        }

        private fun arrayElement(type: Int): StorageElement {
            return storageElement(lowering.declarations.arrayElement(TypeIndex(type)))
        }

        private fun pushElement(
            element: StorageElement,
            valueSlot: Int,
        ) {
            when (element) {
                StorageElement.BYTE, StorageElement.CHAR, StorageElement.INT -> emit.load(LocalKind.Int, valueSlot)
                StorageElement.LONG -> emit.load(LocalKind.Long, valueSlot)
                StorageElement.FLOAT -> {
                    emit.load(LocalKind.Int, valueSlot)
                    emit.invokeStatic(INT_BITS_TO_FLOAT)
                }
                StorageElement.DOUBLE -> {
                    emit.load(LocalKind.Long, valueSlot)
                    emit.invokeStatic(LONG_BITS_TO_DOUBLE)
                }
                StorageElement.REFERENCE -> emit.load(LocalKind.Reference, valueSlot)
            }
            element.narrow(emit)
        }

        private fun binary(instruction: Instruction) {

            val left = slot(stackKinds.size - 2)
            val right = slot(stackKinds.size - 1)
            val kind = if (stackKinds.last() == StackValueKind.WIDE) LocalKind.Long else LocalKind.Int

            emit.load(kind, left)
            emit.load(kind, right)
            emit.insn(instruction)
            emit.store(kind, left)

            stackKinds.removeAt(stackKinds.lastIndex)
        }

        private inline fun push(
            kind: StackValueKind,
            emission: () -> Unit,
        ) {

            emission()
            val local = when (kind) {
                StackValueKind.NARROW -> LocalKind.Int
                StackValueKind.WIDE -> LocalKind.Long
                StackValueKind.OBJECT -> LocalKind.Reference
            }
            emit.store(local, slot(stackKinds.size))

            stackKinds += kind
        }

        private fun replace(first: Int) {

            emit.store(LocalKind.Reference, slot(first))
            while (stackKinds.size > first) {
                stackKinds.removeAt(stackKinds.lastIndex)
            }

            stackKinds += StackValueKind.OBJECT
        }

        private fun slot(depth: Int): Int {
            return FIRST_SLOT + 2 * depth
        }
    }

    private enum class StackValueKind {
        NARROW,
        WIDE,
        OBJECT,
    }

    private companion object {
        const val OBJECT_ARRAY = "[Ljava/lang/Object;"
        const val INSTALLATION_LOCAL = 0
        const val BINDING_LOCAL = 1
        const val SEGMENT_LOCAL = 2
        const val FIRST_SLOT = 3
        const val EXPRESSIONS_PER_METHOD = 256
    }
}
