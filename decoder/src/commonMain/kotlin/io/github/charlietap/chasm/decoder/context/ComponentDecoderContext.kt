package io.github.charlietap.chasm.decoder.context

import io.github.charlietap.chasm.config.ComponentConfig
import io.github.charlietap.chasm.decoder.component.section.ComponentSectionType
import io.github.charlietap.chasm.decoder.reader.WasmBinaryReader
import io.github.charlietap.chasm.decoder.section.SectionSize
import io.github.charlietap.chasm.type.table.TypeWord

internal class ComponentDecoderContext(
    val config: ComponentConfig,
    reader: WasmBinaryReader,
    val moduleContext: ModuleDecoderContext = ModuleDecoderContext(
        config = config.moduleConfig,
        reader = reader,
    ),
    var sectionSize: SectionSize = SectionSize(0u),
    var sectionType: ComponentSectionType = ComponentSectionType.Custom,
) : ReaderContext {

    override var reader: WasmBinaryReader
        get() = moduleContext.reader
        set(value) {
            moduleContext.reader = value
        }

    private val enclosingCoreTypes = ArrayList<ModuleTypesBuilder>()

    inline fun <T> scoped(decode: () -> T): T {

        val coreTypes = moduleContext.types
        enclosingCoreTypes += coreTypes
        moduleContext.types = ModuleTypesBuilder(coreTypes.canonicalizer)

        val decoded = decode()
        moduleContext.types = enclosingCoreTypes.removeAt(enclosingCoreTypes.lastIndex)

        return decoded
    }

    fun declareOuterCoreType(
        count: UInt,
        typeIndex: Int,
    ) {

        val coreTypes = moduleContext.types
        val scope = when {
            count == 0u -> coreTypes
            count <= enclosingCoreTypes.size.toUInt() -> enclosingCoreTypes[enclosingCoreTypes.size - count.toInt()]
            else -> null
        }

        coreTypes.declare(scope?.id(typeIndex) ?: TypeWord.UNKNOWN_ID)
    }
}
