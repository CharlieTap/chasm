package io.github.charlietap.chasm.runtime.resource.allocation

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.table.RTT

@InternalChasmApi
typealias TagAllocator = (Store, RTT) -> Address.Tag

@InternalChasmApi
fun TagAllocator(
    store: Store,
    rtt: RTT,
): Address.Tag {
    return store.heap.registerTag(rtt)
}
