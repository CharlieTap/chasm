package io.github.charlietap.chasm.fixture.runtime.type

import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.tableType
import io.github.charlietap.chasm.fixture.type.tagType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.ExternalType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.TagType

fun externalType(): ExternalType = functionExternalType()

fun functionExternalType(
    definedType: DefinedType = definedType(),
) = ExternalType.Function(definedType)

fun tableExternalType(
    tableType: TableType = tableType(),
) = ExternalType.Table(tableType)

fun memoryExternalType(
    memoryType: MemoryType = memoryType(),
) = ExternalType.Memory(memoryType)

fun globalExternalType(
    globalType: GlobalType = globalType(),
) = ExternalType.Global(globalType)

fun tagExternalType(
    tagType: TagType = tagType(),
) = ExternalType.Tag(tagType)
