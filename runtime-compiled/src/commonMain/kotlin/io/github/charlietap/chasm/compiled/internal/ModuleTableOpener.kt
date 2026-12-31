package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.format.MODULE_TABLE_HEADER_BYTES
import io.github.charlietap.chasm.compiled.format.MalformedModuleTableException
import io.github.charlietap.chasm.compiled.format.ModuleTable
import io.github.charlietap.chasm.compiled.format.ModuleTableReader
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.declarations.DataReader
import io.github.charlietap.chasm.declarations.DataSource
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import java.io.IOException

internal class OpenedTable(
    val table: ModuleTable,
    val declared: ModuleInterface,
    val data: DataSource,
    val payloadLength: Long,
)

internal class ModuleTableOpener(
    private val reader: ModuleTableReader,
) {

    fun open(
        resources: ModuleResources,
        root: String,
        key: Long,
    ): ChasmResult<OpenedTable, CompiledModuleError> {

        val path = moduleResource(root)

        return try {
            val source = resources.data(path) ?: return malformed("resource $path is missing")
            source.open().use { opened -> readTable(path, source, opened, key) }
        } catch (_: IOException) {
            unreadable("resource $path cannot be read")
        } catch (failure: MalformedModuleTableException) {
            malformed("resource $path is malformed: ${failure.reason}")
        }
    }

    private fun readTable(
        path: String,
        source: DataSource,
        opened: DataReader,
        key: Long,
    ): ChasmResult<OpenedTable, CompiledModuleError> {

        val length = opened.length ?: return malformed("resource $path has no known length")
        if (length < MODULE_TABLE_HEADER_BYTES) {
            return malformed("resource $path is malformed: the header is cut short")
        }

        val header = reader.header(opened.read(0, MODULE_TABLE_HEADER_BYTES))
        if (header.key != key) {
            return malformed("resource $path belongs to another build of the module")
        }
        if (header.resourceLength != length) {
            return malformed("resource $path holds $length bytes but was written with ${header.resourceLength}")
        }

        val table = reader.table(opened.read(0, header.tableLength))
        val section = table.types()
        val types = section.moduleTypes.types
        val declared = ModuleInterface(section, table.imports(types), table.exports(types))
        table.checkNames()

        return ChasmResult.Success(OpenedTable(table, declared, source, header.resourceLength - header.tableLength))
    }
}
