package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import kotlin.test.Test
import kotlin.test.assertEquals

class SpillKindTest {

    @Test
    fun `a wide constant held only in a narrow home is not spilled`() {

        val kind = spillKind(SlotKindFlow.ANY_WIDE, SlotKindFlow.UNDEFINED, SlotKindFlow.homeBit(SlotKindFlow.INT))

        assertEquals(SlotKindFlow.NONE, kind)
    }

    @Test
    fun `a wide constant held in a wide home is spilled from it`() {

        val held = SlotKindFlow.homeBit(SlotKindFlow.INT) or SlotKindFlow.homeBit(SlotKindFlow.DOUBLE)

        val kind = spillKind(SlotKindFlow.ANY_WIDE, SlotKindFlow.UNDEFINED, held)

        assertEquals(SlotKindFlow.DOUBLE, kind)
    }

    @Test
    fun `a narrow constant is spilled from any held home`() {

        val kind = spillKind(SlotKindFlow.ANY_NARROW, SlotKindFlow.UNDEFINED, SlotKindFlow.homeBit(SlotKindFlow.INT))

        assertEquals(SlotKindFlow.INT, kind)
    }
}
