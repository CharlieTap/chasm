package io.github.charlietap.chasm.jvm

internal fun baselineProfileRules(config: CompileConfig): String {

    if (config.target != CompileTarget.ART) {
        return ""
    }

    val entryPath = config.className.replace('.', '/')
    return """
        HL$entryPath;->**(**)**
        HL$entryPath${'$'}*;->**(**)**
        """.trimIndent() + "\n"
}
