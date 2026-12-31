package io.github.charlietap.chasm.fixture.runtime.type

import io.github.charlietap.chasm.fixture.type.table.referenceTypeWord
import io.github.charlietap.chasm.runtime.type.ReferenceTypeTest
import io.github.charlietap.chasm.type.table.TypeWord

fun referenceTypeTest(type: TypeWord = referenceTypeWord()) = ReferenceTypeTest.from(type)
