package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.format.MODULE_TABLE_HEADER_BYTES
import io.github.charlietap.chasm.compiled.format.MalformedModuleTableException
import io.github.charlietap.chasm.compiled.format.ModuleTable
import io.github.charlietap.chasm.compiled.format.ModuleTableReader
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.declarations.DataReader
import io.github.charlietap.chasm.declarations.DataSource
import java.io.IOException

internal sealed interface TableOpening {

    class Opened(
        val table: ModuleTable,
        val declared: ModuleInterface,
        val data: DataSource,
        val payloadLength: Long,
    ) : TableOpening

    class Rejected(
        val reason: String,
    ) : TableOpening
}

internal class ModuleTableOpener(
    private val reader: ModuleTableReader,
) {

    fun open(
        resources: ModuleResources,
        root: String,
        key: Long,
    ): TableOpening {

        val path = moduleResource(root)

        return try {
            val source = resources.data(path) ?: return TableOpening.Rejected("resource $path is missing")
            source.open().use { opened -> readTable(path, source, opened, key) }
        } catch (_: IOException) {
            TableOpening.Rejected("resource $path cannot be read")
        } catch (failure: MalformedModuleTableException) {
            TableOpening.Rejected("resource $path is malformed: ${failure.reason}")
        }
    }

    private fun readTable(
        path: String,
        source: DataSource,
        opened: DataReader,
        key: Long,
    ): TableOpening {

        val length = opened.length ?: return TableOpening.Rejected("resource $path has no known length")
        if (length < MODULE_TABLE_HEADER_BYTES) {
            return TableOpening.Rejected("resource $path is malformed: the header is cut short")
        }

        val header = reader.header(opened.read(0, MODULE_TABLE_HEADER_BYTES))
        if (header.key != key) {
            return TableOpening.Rejected("resource $path belongs to another build of the module")
        }
        if (header.resourceLength != length) {
            return TableOpening.Rejected("resource $path holds $length bytes but was written with ${header.resourceLength}")
        }

        val table = reader.table(opened.read(0, header.tableLength))
        val types = table.types()
        val declared = ModuleInterface(types, table.imports(types.definedTypes), table.exports(types.definedTypes))
        table.checkNames()

        return TableOpening.Opened(table, declared, source, header.resourceLength - header.tableLength)
    }
}
