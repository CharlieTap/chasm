package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.internal.DescriptorEntry
import io.github.charlietap.chasm.system1.internal.DescriptorRelease
import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.Session

internal fun descriptorTable(
    vararg entries: DescriptorEntry,
    limit: Int = 64,
): DescriptorTable {
    return DescriptorTable(limit).apply {
        entries.forEach { entry ->
            val _ = insert(entry)
        }
    }
}

internal fun session(table: DescriptorTable = descriptorTable()): Session {
    return Session(DescriptorRelease(table))
}

internal fun sessionInCall(
    table: DescriptorTable = descriptorTable(),
    pages: ULong = 1u,
): Session {
    return session(table).apply {
        beginCall(memory(store(), memoryType(limits = limits(pages))))
    }
}

internal fun dropSession(table: DescriptorTable) {
    val _ = session(table)
}

internal suspend fun dropGuest(
    engine: TestEngine,
    bytes: ByteArray,
    config: WasiConfig,
) {
    val _ = guest(engine, bytes, config)
}

internal fun Session.writeText(
    pointer: Int,
    text: String,
): Int {
    val bytes = text.encodeToByteArray()
    memory.write(pointer, bytes, 0, bytes.size)
    return bytes.size
}

internal fun Session.readText(
    pointer: Int,
    length: Int,
): String {
    val bytes = ByteArray(length)
    memory.read(pointer, bytes, 0, length)
    return bytes.decodeToString()
}

internal fun Session.writeVector(
    index: Int,
    pointer: Int,
    length: Int,
) {
    memory.writeInt(index * 8, pointer)
    memory.writeInt(index * 8 + 4, length)
}
