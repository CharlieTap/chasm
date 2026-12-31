package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.openSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.type.DefinedType
import kotlin.test.Test
import kotlin.test.assertEquals

class StoreTypesTest {

    @Test
    fun `allocating a module twice gives the same runtime types`() {

        val storeTypes = StoreTypes()
        val moduleTypes = moduleTypes(listOf(recursiveType(listOf(openSubType())), recursiveType(listOf(finalSubType()))))

        val rtts = List(2) { storeTypes.allocate(moduleTypes)?.rtt(1) }

        assertEquals(listOf(RTT(1), RTT(1)), rtts)
    }

    @Test
    fun `type indexes with equal types share a runtime type`() {

        val storeTypes = StoreTypes()
        val moduleTypes = moduleTypes(listOf(recursiveType(), recursiveType()))

        val instanceTypes = storeTypes.allocate(moduleTypes)

        assertEquals(instanceTypes?.rtt(0), instanceTypes?.rtt(1))
    }

    @Test
    fun `a host type shares the runtime type of an equal module type`() {

        val storeTypes = StoreTypes()
        val recursiveType = recursiveType(listOf(openSubType(), finalSubType()))

        val rtt = storeTypes.allocate(moduleTypes(listOf(recursiveType)))?.rtt(1)

        assertEquals(rtt, storeTypes.rtt(DefinedType(recursiveType, 1)))
    }
}
