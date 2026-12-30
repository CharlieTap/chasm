package io.github.charlietap.chasm.dex

import kotlin.test.Test
import kotlin.test.assertEquals

class BaselineProfileEncoderTest {

    @Test
    fun `two DEX files encode to format 015 with one record for each file that has data`() {

        val files = listOf(
            DexFileProfile("classes.dex", 0x11223344, typeCount = 6, methodCount = 10, classIndexes = intArrayOf(1, 4), methodIndexes = intArrayOf(2, 3, 9)),
            DexFileProfile("classes2.dex", 0xAABBCCDD.toInt(), typeCount = 3, methodCount = 2, classIndexes = intArrayOf(), methodIndexes = intArrayOf(1)),
        )

        val profile = BaselineProfileEncoder().encode(files)

        assertEquals(
            "70726f00" + "30313500" + "03000000" +
                "00000000" + "3c000000" + "35000000" + "00000000" +
                "02000000" + "71000000" + "08000000" + "00000000" +
                "03000000" + "79000000" + "20000000" + "00000000" +
                "0200" +
                "44332211" + "06000000" + "0a000000" + "0b00" + "636c61737365732e646578" +
                "ddccbbaa" + "03000000" + "02000000" + "0c00" + "636c6173736573322e646578" +
                "0000" + "0200" + "0100" + "0300" +
                "0000" + "0e000000" + "0100" + "0200" + "0000" + "0100" + "0000" + "0600" + "0000" +
                "0100" + "06000000" + "0100" + "0100" + "0000",
            profile.toHexString(),
        )
    }

    @Test
    fun `a profile with no classes and no methods holds only its DEX files`() {

        val files = listOf(DexFileProfile("classes.dex", 1, typeCount = 1, methodCount = 0, classIndexes = intArrayOf(), methodIndexes = intArrayOf()))

        val profile = BaselineProfileEncoder().encode(files)

        assertEquals(
            "70726f00" + "30313500" + "01000000" +
                "00000000" + "1c000000" + "1b000000" + "00000000" +
                "0100" + "01000000" + "01000000" + "00000000" + "0b00" + "636c61737365732e646578",
            profile.toHexString(),
        )
    }

    @Test
    fun `the first and the last index a DEX file can hold are encoded`() {

        val files = listOf(
            DexFileProfile("classes.dex", 1, typeCount = 65_536, methodCount = 65_536, classIndexes = intArrayOf(0, 65_535), methodIndexes = intArrayOf(0, 65_535)),
        )

        val profile = BaselineProfileEncoder().encode(files)

        assertEquals(
            "70726f00" + "30313500" + "03000000" +
                "00000000" + "3c000000" + "1b000000" + "00000000" +
                "02000000" + "57000000" + "08000000" + "00000000" +
                "03000000" + "5f000000" + "10000000" + "00000000" +
                "0100" + "01000000" + "00000100" + "00000100" + "0b00" + "636c61737365732e646578" +
                "0000" + "0200" + "0000" + "ffff" +
                "0000" + "0a000000" + "0100" + "0000" + "0000" + "ffff" + "0000",
            profile.toHexString(),
        )
    }
}
