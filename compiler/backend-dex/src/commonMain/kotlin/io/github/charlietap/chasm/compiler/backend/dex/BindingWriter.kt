package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.INSTALLATION_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.installationAccessor
import io.github.charlietap.chasm.compiler.backend.abi.installationIndex
import io.github.charlietap.chasm.compiler.backend.dex.abi.bindingField
import io.github.charlietap.chasm.compiler.backend.dex.abi.bindingPartField
import io.github.charlietap.chasm.compiler.backend.dex.abi.method
import io.github.charlietap.chasm.compiler.backend.dex.abi.referenceType
import io.github.charlietap.chasm.compiler.backend.module.BindingPlan
import io.github.charlietap.chasm.compiler.backend.module.BoundField
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings
import io.github.charlietap.dexter.ClassAccess
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.ClassType
import io.github.charlietap.dexter.CodeEmitter
import io.github.charlietap.dexter.ConstructorAccess
import io.github.charlietap.dexter.DexConstructor
import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexMethod
import io.github.charlietap.dexter.DexType
import io.github.charlietap.dexter.MemberAccess
import io.github.charlietap.dexter.Reg

internal class BindingWriter(
    private val plan: BindingPlan,
    private val names: GeneratedClassNames,
) {

    fun write(
        destination: MetadataClasses,
        used: UsedBindings,
    ): List<String> {

        val fieldsByPart = used.ordinals().map { ordinal -> plan.field(plan.resource(ordinal)) }.groupBy(BoundField::part)
        val parts = (fieldsByPart.keys + GeneratedClassNames.ROOT_BINDING_PART).distinct().sorted()
        val heldParts = parts.filter { part -> part != GeneratedClassNames.ROOT_BINDING_PART }

        parts.forEach { part ->
            val held = if (part == GeneratedClassNames.ROOT_BINDING_PART) heldParts else emptyList()
            destination.write { file -> writeClass(file, part, fieldsByPart[part].orEmpty(), held) }
        }

        return parts.map(names::binding)
    }

    private fun writeClass(
        file: DexFile,
        part: Int,
        fields: List<BoundField>,
        heldParts: List<Int>,
    ) {

        val owner = ClassType(names.binding(part))
        val builder = file.addClass(owner, DexType.Object, access = ClassAccess.PackageFinal)
        fields.forEach { field -> builder.addInstanceField(bindingField(names, field), MemberAccess.Package) }
        heldParts.forEach { held -> builder.addInstanceField(bindingPartField(names, held), MemberAccess.Package) }

        val fieldGroups = fields.chunked(plan.limits.fieldsPerMethod)
        val bindMethods = fieldGroups.indices.map { group -> DexMethod(owner, "$BIND$group", DexType.Void, owner, INSTALLATION) }
        fieldGroups.forEachIndexed { group, groupFields -> bind(builder, bindMethods[group], groupFields) }

        builder.beginConstructor(DexConstructor(owner, INSTALLATION), registerCount = CONSTRUCTOR_REGISTERS, access = ConstructorAccess.Package).apply {
            val installation = parameter(0)
            invokeConstructor(DexConstructor(DexType.Object), self)
            heldParts.forEach { held ->
                val heldType = ClassType(names.binding(held))
                newInstance(HELD, heldType)
                invokeConstructor(DexConstructor(heldType, INSTALLATION), HELD, installation)
                putField(HELD, self, bindingPartField(names, held))
            }
            bindMethods.forEach { bindMethod -> invokeStatic(bindMethod, self, installation) }
            returnVoid()
            finish()
        }
    }

    private fun bind(
        builder: ClassBuilder,
        method: DexMethod,
        fields: List<BoundField>,
    ) {
        builder.beginStaticMethod(method, registerCount = BIND_REGISTERS, access = MemberAccess.Private).apply {
            val binding = parameter(0)
            val installation = parameter(1)
            fields.forEach { field ->
                load(plan.resource(field.ordinal), field, installation)
                putField(VALUE, binding, bindingField(names, field))
            }
            returnVoid()
            finish()
        }
    }

    private fun CodeEmitter.load(
        resource: Resource,
        field: BoundField,
        installation: Reg,
    ) {

        val returns = when (resource) {
            Resource.Instance -> {
                invokeVirtual(INSTALLATION_INSTANCE.method, installation)
                INSTALLATION_INSTANCE.returns
            }
            Resource.Unsafe -> {
                invokeStatic(UNSAFE_INSTANCE.method)
                UNSAFE_INSTANCE.returns
            }
            else -> {
                val accessor = checkNotNull(installationAccessor(resource)) { "$resource has no binding field" }
                const(INDEX, installationIndex(resource))
                invokeVirtual(accessor.method, installation, INDEX)
                accessor.returns
            }
        }
        moveResult(VALUE)

        if (field.descriptor != returns) {
            checkCast(VALUE, referenceType(field.descriptor))
        }
    }

    private companion object {
        const val BIND = "bind"
        const val CONSTRUCTOR_REGISTERS = 3
        const val BIND_REGISTERS = 5
        val VALUE = Reg(0)
        val HELD = Reg(0)
        val INDEX = Reg(2)
        val INSTALLATION = ClassType(CODE_INSTALLATION)
    }
}
