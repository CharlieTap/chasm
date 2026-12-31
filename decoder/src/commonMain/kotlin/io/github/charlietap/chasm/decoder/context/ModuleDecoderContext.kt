package io.github.charlietap.chasm.decoder.context

import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.reader.WasmBinaryReader
import io.github.charlietap.chasm.decoder.section.SectionSize
import io.github.charlietap.chasm.decoder.section.SectionType

internal class ModuleDecoderContext(
    config: ModuleConfig,
    reader: WasmBinaryReader,
    imports: List<Import> = emptyList(),
    requiresDataCount: Boolean = false,
    override var nameSectionSize: UInt = 0u,
    override var sectionSize: SectionSize = SectionSize(0u),
    override var sectionType: SectionType = SectionType.Custom,
    types: ModuleTypesBuilder = ModuleTypesBuilder(),
    index: Int = 0,
) : CodeBodyDecoderContext(config, reader, requiresDataCount, index, types),
    ModuleContext,
    NameSectionContext,
    SectionContext {

    override var imports: List<Import> = imports
        set(value) {
            field = value
            importCounts = ImportCounts(value)
        }

    var importCounts = ImportCounts(imports)
        private set

    internal fun reset() {
        imports = emptyList()
        requiresDataCount = false
        nameSectionSize = 0u
        sectionSize = SectionSize(0u)
        sectionType = SectionType.Custom
        types = ModuleTypesBuilder()
        index = 0
    }
}
