package com.tap.chasm.imports

import com.test.chasm.GameService
import kotlin.time.Clock

internal class GameImports(
    private val levels: Map<Int, ByteArray>,
) : GameService.Imports {

    context(instance: GameService)
    override fun log(message: String) {
        println(message)
    }

    context(instance: GameService)
    override fun currentTimeMillis(): Long {
        return Clock.System.now().toEpochMilliseconds()
    }

    context(instance: GameService)
    override fun loadLevel(
        level: Int,
        buffer: Int,
        capacity: Int,
    ): Int {

        val bytes = levels.getValue(level)
        check(bytes.size <= capacity) { "Level $level is too large" }
        instance.memory.writeBytes(buffer, bytes)

        return bytes.size
    }

    context(instance: GameService)
    override fun playSound(
        sound: Int,
        volume: Float,
    ) {
        println("Playing sound $sound at $volume")
    }

    context(instance: GameService)
    override fun drawSprite(
        sprite: Int,
        x: Float,
        y: Float,
    ) {
        println("Drawing sprite $sprite at $x, $y with a score of ${instance.score}")
    }
}
