package io.github.charlietap.chasm.fixture.type.table

fun typesInts(
    subTypeCounts: IntArray = intArrayOf(1),
    starts: IntArray = intArrayOf(0, 2),
    words: IntArray = intArrayOf(1, 0),
    size: Int = subTypeCounts.size,
    end: Int = words.size,
): IntArray {
    return intArrayOf(size, end) + subTypeCounts + starts + words
}
