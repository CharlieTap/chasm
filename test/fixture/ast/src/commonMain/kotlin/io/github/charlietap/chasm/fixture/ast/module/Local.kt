package io.github.charlietap.chasm.fixture.ast.module

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.Local
import io.github.charlietap.chasm.fixture.type.table.typeWord
import io.github.charlietap.chasm.type.table.TypeWord

fun local(
    idx: Index.LocalIndex = Index.LocalIndex(0u),
    type: TypeWord = typeWord(),
) = Local(
    idx = idx,
    type = type,
)
