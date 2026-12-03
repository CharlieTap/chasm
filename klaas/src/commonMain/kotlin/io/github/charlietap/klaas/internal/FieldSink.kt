package io.github.charlietap.klaas.internal

internal class FieldSink {

    var bytes = ByteArray(1024)
        private set

    var size = 0
        private set

    var count = 0
        private set

    var sites = IntArray(64)
        private set

    var siteCount = 0
        private set

    private var relocatable = false

    fun clear(relocatable: Boolean) {
        this.relocatable = relocatable
        size = 0
        count = 0
        siteCount = 0
    }

    fun field(
        access: Int,
        name: Int,
        descriptor: Int,
    ) {
        if (size + 8 > bytes.size) {
            bytes = bytes.grown(size + 8)
        }
        putU16(bytes, size, access)
        index(size + 2, name)
        index(size + 4, descriptor)
        putU16(bytes, size + 6, 0)
        size += 8
        count++
    }

    fun add(
        source: ByteArray,
        fields: Int,
        sourceSites: IntArray,
        map: IntArray,
    ) {
        if (size + source.size > bytes.size) {
            bytes = bytes.grown(size + source.size)
        }
        source.copyInto(bytes, size)
        for (sourceSite in sourceSites) {
            index(size + sourceSite, map[getU16(bytes, size + sourceSite)])
        }
        size += source.size
        count += fields
    }

    private fun index(
        at: Int,
        index: Int,
    ) {
        putU16(bytes, at, index)
        if (relocatable) {
            if (siteCount == sites.size) {
                sites = sites.grown(siteCount + 1)
            }
            sites[siteCount++] = at
        }
    }
}
