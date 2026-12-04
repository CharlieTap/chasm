package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
const val MODULE_TABLE_HEADER_BYTES = 32

@InternalChasmApi
const val NULL_FUNCTION = -1

internal const val MODULE_TABLE_MAGIC = 0x4D534843
internal const val MODULE_TABLE_VERSION = 1
internal const val DIRECTORY_ENTRY_BYTES = 8
internal const val MAGIC_OFFSET = 0
internal const val VERSION_OFFSET = 4
internal const val KEY_OFFSET = 8
internal const val TABLE_LENGTH_OFFSET = 16
internal const val SECTION_COUNT_OFFSET = 20
internal const val RESOURCE_LENGTH_OFFSET = 24
internal const val NO_INDEX = -1
internal const val NO_COUNT = -1
internal const val EXTERNAL_FUNCTION = 0
internal const val EXTERNAL_TABLE = 1
internal const val EXTERNAL_MEMORY = 2
internal const val EXTERNAL_GLOBAL = 3
internal const val EXTERNAL_TAG = 4
internal const val BITS_SOURCE = 0
internal const val FUNCTION_SOURCE = 1
internal const val GLOBAL_SOURCE = 2
internal const val PROGRAM_SOURCE = 3
internal const val FILL_FUNCTIONS = 0
internal const val COPY_ELEMENT = 1
internal const val DROP_ELEMENT = 2
internal const val UNSIGNED_INT = 0xFFFFFFFFL
internal const val SECTIONS_START = MODULE_TABLE_HEADER_BYTES + 15L * DIRECTORY_ENTRY_BYTES
internal const val DATA_ROW_BYTES = 16
internal const val MEMORY_STEP_BYTES = 33
internal const val PROGRAM_ENTRY_BYTES = 9
internal const val INDEXED_NAME_BYTES = 8
internal const val LOCAL_NAMES_BYTES = 8
