package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroup
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroupBuilder
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlan
import io.github.charlietap.chasm.compiler.backend.shape.GroupResult
import io.github.charlietap.chasm.compiler.backend.shape.OfferedGroups
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.coroutines.cancellation.CancellationException

@InternalChasmApi
class ChunkWork<F>(
    private val units: Int,
) : ChunkHelpers<F> {

    override val buildsOnOtherWorkers: Boolean = true

    private val lock = ReentrantLock()

    private val helpable = lock.newCondition()

    private val open = ArrayDeque<Round>()

    private var nextUnit = 0

    private var producers = 0

    fun claimUnit(): Int? {
        return lock.withLock {
            if (nextUnit < units) {
                producers++
                nextUnit++
            } else {
                null
            }
        }
    }

    fun finishUnit() {
        lock.withLock {
            producers--
            if (productionEnded()) {
                helpable.signalAll()
            }
        }
    }

    override fun offer(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        groups: List<ChunkGroup>,
    ): OfferedGroups<F> {

        val round = Round(plan, chunks, groups)
        if (groups.isNotEmpty()) {
            lock.withLock {
                open += round
                helpable.signalAll()
            }
        }

        return round
    }

    fun help(
        scope: ParallelTaskScope,
        builder: ChunkGroupBuilder<F>,
    ) {
        val claim = lock.withLock { claimOffered() } ?: return
        build(scope, claim, builder)
    }

    fun helpUntilClosed(
        scope: ParallelTaskScope,
        builder: ChunkGroupBuilder<F>,
    ) {
        while (true) {
            scope.ensureActive()
            val claim = lock.withLock { nextClaim() } ?: return
            build(scope, claim, builder)
        }
    }

    private fun nextClaim(): Claim? {
        while (true) {
            val claim = claimOffered()
            if (claim != null) {
                return claim
            }
            if (productionEnded()) {
                return null
            }
            helpable.awaitUninterruptibly()
        }
    }

    private fun productionEnded(): Boolean {
        return nextUnit >= units && producers == 0
    }

    private fun claimOffered(): Claim? {
        while (open.isNotEmpty()) {
            val round = open.first()
            val index = round.claimForHelper()
            if (index != null) {
                return Claim(round, index)
            }
            open.removeFirst()
        }
        return null
    }

    private fun build(
        scope: ParallelTaskScope,
        claim: Claim,
        builder: ChunkGroupBuilder<F>,
    ) {

        val round = claim.round
        val outcome = try {
            scope.ensureActive()
            if (lock.withLock { round.cancelled }) {
                GroupOutcome.Withdrawn
            } else {
                val group = round.groups[claim.index]
                GroupOutcome.Built(GroupResult(group, builder.build(round.plan, round.chunks, group)))
            }
        } catch (failure: Throwable) {
            GroupOutcome.Failed(failure)
        }

        lock.withLock {
            round.complete(claim.index, outcome)
        }

        if (outcome is GroupOutcome.Failed && outcome.failure is CancellationException) {
            throw outcome.failure
        }
    }

    private inner class Claim(
        val round: Round,
        val index: Int,
    )

    private sealed interface GroupOutcome<out F> {

        class Built<out F>(
            val result: GroupResult<F>,
        ) : GroupOutcome<F>

        class Failed(
            val failure: Throwable,
        ) : GroupOutcome<Nothing>

        data object Withdrawn : GroupOutcome<Nothing>
    }

    private inner class Round(
        val plan: FunctionPlan,
        val chunks: ChunkPlan,
        val groups: List<ChunkGroup>,
    ) : OfferedGroups<F> {

        private val helpersDone = lock.newCondition()

        private var next = 0

        private var outstanding = 0

        private val outcomes = arrayOfNulls<GroupOutcome<F>>(groups.size)

        var cancelled = false
            private set

        override fun claim(): ChunkGroup? {
            return lock.withLock {
                if (cancelled || next >= groups.size) null else groups[next++]
            }
        }

        fun claimForHelper(): Int? {
            if (cancelled || next >= groups.size) {
                return null
            }
            outstanding++
            return next++
        }

        fun complete(
            index: Int,
            outcome: GroupOutcome<F>,
        ) {
            outcomes[index] = outcome
            outstanding--
            if (outstanding == 0) {
                helpersDone.signalAll()
            }
        }

        override fun results(): List<GroupResult<F>> {

            val collected = lock.withLock {
                check(!cancelled) { "the results of a closed round were read" }
                awaitHelpers()
                outcomes.copyOf()
            }

            val results = ArrayList<GroupResult<F>>()
            for (outcome in collected) {
                when (outcome) {
                    is GroupOutcome.Failed -> throw outcome.failure
                    is GroupOutcome.Built -> results += outcome.result
                    GroupOutcome.Withdrawn, null -> Unit
                }
            }

            return results
        }

        override fun close() {
            lock.withLock {
                cancelled = true
                awaitHelpers()
            }
        }

        private fun awaitHelpers() {
            open.remove(this)
            while (outstanding > 0) {
                helpersDone.awaitUninterruptibly()
            }
        }
    }
}
