package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class MethodSizes(
    val total: Int,
    val before: IntArray,
    val inlineAccess: Int,
) {

    fun reach(
        start: Int,
        budget: Int,
        end: Int,
    ): Int {

        val limit = before[start].toLong() + budget
        var low = start + 1
        var high = end
        while (low < high) {
            val middle = (low + high + 1) ushr 1
            if (before[middle] <= limit) {
                low = middle
            } else {
                high = middle - 1
            }
        }

        return low
    }

    fun after(
        measured: MethodSizes,
        measuredPositions: Int,
    ): MethodSizes {

        val positions = before.size - 1
        if (measuredPositions >= positions) {
            return measured
        }

        val continued = IntArray(before.size)
        measured.before.copyInto(continued, endIndex = measuredPositions + 1)
        val offset = measured.before[measuredPositions] - before[measuredPositions]
        for (position in measuredPositions + 1..positions) {
            continued[position] = before[position] + offset
        }

        return MethodSizes(total + offset, continued, measured.inlineAccess)
    }
}

@InternalChasmApi
interface SizeEstimate {

    val total: Int

    fun sizes(): MethodSizes
}

@InternalChasmApi
interface SizeEstimator {

    fun estimate(plan: FunctionPlan): SizeEstimate
}
