package io.github.charlietap.chasm.system1.internal

import kotlin.test.Test
import kotlin.test.assertEquals

class LayoutTest {

    @Test
    fun `a descriptor stat matches fdstat`() {
        assertEquals(24, DescriptorStatLayout.SIZE)
        assertEquals(
            listOf(0, 2, 8, 16),
            listOf(
                DescriptorStatLayout.FILETYPE,
                DescriptorStatLayout.FLAGS,
                DescriptorStatLayout.RIGHTS,
                DescriptorStatLayout.INHERITED_RIGHTS,
            ),
        )
    }

    @Test
    fun `a stat matches filestat`() {
        assertEquals(64, StatLayout.SIZE)
        assertEquals(
            listOf(0, 8, 16, 24, 32, 40, 48, 56),
            listOf(
                StatLayout.DEVICE,
                StatLayout.INODE,
                StatLayout.FILETYPE,
                StatLayout.LINK_COUNT,
                StatLayout.FILE_SIZE,
                StatLayout.ACCESS_TIME,
                StatLayout.MODIFICATION_TIME,
                StatLayout.CHANGE_TIME,
            ),
        )
    }

    @Test
    fun `a preopen stat matches prestat`() {
        assertEquals(8, PreopenStatLayout.SIZE)
        assertEquals(listOf(0, 4), listOf(PreopenStatLayout.TAG, PreopenStatLayout.NAME_LENGTH))
    }

    @Test
    fun `a directory entry matches dirent`() {
        assertEquals(24, DirectoryEntryLayout.SIZE)
        assertEquals(
            listOf(0, 8, 16, 20),
            listOf(
                DirectoryEntryLayout.NEXT_COOKIE,
                DirectoryEntryLayout.INODE,
                DirectoryEntryLayout.NAME_LENGTH,
                DirectoryEntryLayout.FILETYPE,
            ),
        )
    }

    @Test
    fun `a subscription matches its clock and descriptor forms`() {
        assertEquals(48, SubscriptionLayout.SIZE)
        assertEquals(
            listOf(0, 8, 16, 16, 24, 32, 40),
            listOf(
                SubscriptionLayout.USER_DATA,
                SubscriptionLayout.TAG,
                SubscriptionLayout.DESCRIPTOR,
                SubscriptionLayout.CLOCK_ID,
                SubscriptionLayout.TIMEOUT,
                SubscriptionLayout.PRECISION,
                SubscriptionLayout.CLOCK_FLAGS,
            ),
        )
    }

    @Test
    fun `an event matches its witx record`() {
        assertEquals(32, EventLayout.SIZE)
        assertEquals(
            listOf(0, 8, 10, 16, 24),
            listOf(
                EventLayout.USER_DATA,
                EventLayout.ERRNO,
                EventLayout.TYPE,
                EventLayout.BYTE_COUNT,
                EventLayout.FLAGS,
            ),
        )
    }
}
