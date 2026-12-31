package io.github.charlietap.chasm.fixture.runtime.instance

import io.github.charlietap.chasm.fixture.runtime.type.rtt
import io.github.charlietap.chasm.runtime.instance.TagInstance
import io.github.charlietap.chasm.type.table.RTT

fun tagInstance(
    rtt: RTT = rtt(),
    parameterCount: Int = 0,
) = TagInstance(
    rtt = rtt,
    parameterCount = parameterCount,
)
