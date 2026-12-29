import com.tap.chasm.createFactorialService
import com.tap.chasm.createGameService
import com.tap.chasm.createInteropService
import com.tap.chasm.createMixer
import com.tap.chasm.createStringService

suspend fun main() {
    setRootText(runDemo())
}

suspend fun runDemo(): String {
    val factorialService = createFactorialService()
    val stringService = createStringService()
    val interopService = createInteropService()
    val gameService = createGameService()
    val mixer = createMixer()

    val output = mutableListOf<String>()

    val factorial = factorialService.factorial(10)
    output += "factorial: $factorial"

    val truncated = stringService.truncate("abcde")
    output += "truncate function: $truncated"

    val truncateNullTerminated = stringService.truncateNullTerminated("foobar")
    output += "truncate null terminated function: $truncateNullTerminated"

    val truncateLenPrefixed = stringService.truncateLenPrefixed("hijkl")
    output += "truncate len prefixed function: $truncateLenPrefixed"

    val truncatePacked = stringService.truncatePacked("packed")
    output += "truncate packed function: $truncatePacked"

    val interopMultipleReturn = interopService.interopMultipleReturn()
    output += "interop int: ${interopService.intFunction()}"
    output += "interop long: ${interopService.longFunction()}"
    output += "interop float: ${interopService.floatFunction()}"
    output += "interop double: ${interopService.doubleFunction()}"
    output += "interop i32 param: ${interopService.identityI32(123)}"
    output += "interop i64 param: ${interopService.identityI64(456)}"
    output += "interop f32 param: ${interopService.identityF32(7.5f)}"
    output += "interop f64 param: ${interopService.identityF64(8.25)}"
    output += "interop mixed params: ${interopService.mixedNumericFunction(1, 2, 3.5f, 4.25)}"
    output += "interop multi return: r0 = ${interopMultipleReturn.r0}, r1 = ${interopMultipleReturn.r1}, r2 = ${interopMultipleReturn.r2}, r3 = ${interopMultipleReturn.r3}"
    output += "interop pointer and length string: ${interopService.pointerAndLengthString()}"
    output += "interop length prefixed string: ${interopService.lengthPrefixedString()}"
    output += "interop null terminated string: ${interopService.nullTerminatedString()}"
    output += "interop packed string: ${interopService.packedI64String()}"
    output += "interop immutable global: ${interopService.immutableGlobal}"
    output += "interop mutable global before: ${interopService.mutableGlobal}"
    interopService.unitFunction()
    output += "interop mutable global after unit: ${interopService.mutableGlobal}"
    interopService.mutableGlobal = 512
    output += "interop mutable global after write: ${interopService.mutableGlobal}"

    gameService.newGame("Zelda", seed = 3)
    gameService.update(0.5f)
    gameService.save()
    val level = ByteArray(64)
    gameService.memory.readBytes(level, memoryPointer = gameService.map(), bytesToRead = level.size)
    output += "game player: ${gameService.playerName()}"
    output += "game position: ${gameService.playerPosition()}"
    output += "game score: ${gameService.score}"
    output += "game level: ${level.sum()}"

    mixer.run()

    return output.joinToString()
}

internal expect fun setRootText(value: String)
