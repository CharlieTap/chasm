package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.format.TypeGroupKey
import io.github.charlietap.chasm.compiled.format.TypeSection

internal class CompiledTypeKeys(
    private val types: TypeSection,
) {

    private val firstIds = types.moduleTypes.table.recursiveTypes()

    fun key(typeIndex: Int): String {

        val id = types.moduleTypes.id(typeIndex)
        val recursiveTypeIndex = types.moduleTypes.table.recursiveTypeIndex(id)
        val recursiveType = firstIds.binarySearch(id - recursiveTypeIndex)

        return TypeGroupKey.memberKey(types.groupKeys[recursiveType].text(), recursiveTypeIndex)
    }
}
