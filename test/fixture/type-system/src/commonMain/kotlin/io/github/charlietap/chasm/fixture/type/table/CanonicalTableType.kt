package io.github.charlietap.chasm.fixture.type.table

import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.TypeWord

fun canonicalTableType(
    addressType: AddressType = i32AddressType(),
    referenceType: TypeWord = referenceTypeWord(),
    limits: Limits = limits(),
) = CanonicalTableType(
    addressType = addressType,
    referenceType = referenceType,
    limits = limits,
)
