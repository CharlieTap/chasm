package io.github.charlietap.klaas.compare

import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.util.Textifier
import org.objectweb.asm.util.TraceMethodVisitor
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

internal fun main(arguments: Array<String>) {
    require(arguments.size == 2) { "usage: compare <expected directory> <actual directory>" }
    exitProcess(compare(File(arguments[0]), File(arguments[1])))
}

private fun compare(
    expectedDirectory: File,
    actualDirectory: File,
): Int {

    val expectedFiles = classFiles(expectedDirectory)
    val actualFiles = classFiles(actualDirectory)
    var identical = 0
    var different = 0
    var differentMembers = 0

    val missing = expectedFiles.keys - actualFiles.keys
    val extra = actualFiles.keys - expectedFiles.keys
    for (path in missing) {
        println("MISSING $path")
    }
    for (path in extra) {
        println("EXTRA $path")
    }

    for ((path, expectedFile) in expectedFiles) {
        val actualFile = actualFiles[path] ?: continue
        val differences = differences(membersOf(expectedFile.readBytes()), membersOf(actualFile.readBytes()))
        if (differences.isEmpty()) {
            identical++
        } else {
            different++
            differentMembers += differences.size
            for (difference in differences) {
                println("DIFF $path $difference")
            }
        }
    }

    println(
        "classes=${expectedFiles.size} identical=$identical different=$different differentMembers=$differentMembers " +
            "missing=${missing.size} extra=${extra.size}",
    )
    return if (different + missing.size + extra.size == 0) 0 else 1
}

private fun classFiles(directory: File): Map<String, File> {
    return directory.walkTopDown()
        .filter { file -> file.isFile && file.name.endsWith(".class") }
        .associateBy { file -> file.relativeTo(directory).path }
        .toSortedMap()
}

private fun membersOf(bytes: ByteArray): Map<String, String> {

    val node = ClassNode()
    ClassReader(bytes).accept(node, ClassReader.EXPAND_FRAMES)

    val members = sortedMapOf<String, String>()
    members["class"] = listOf(
        "version=${node.version}",
        "access=${node.access}",
        "name=${node.name}",
        "super=${node.superName}",
        "interfaces=${node.interfaces}",
        "source=${node.sourceFile}",
    ).joinToString("\n")

    for (field in node.fields) {
        val key = "field ${field.name}${field.desc}"
        check(members.put(key, "access=${field.access} value=${field.value}") == null) { "$key repeats" }
    }

    for (method in node.methods) {
        val printer = Textifier()
        method.accept(TraceMethodVisitor(printer))
        val text = StringWriter()
        PrintWriter(text).use { writer -> printer.print(writer) }
        val body = text.toString().replace(PUSHED_INT, "PUSH $1").replace(ICONST, "PUSH $1").replace(ICONST_M1, "PUSH -1")
        val key = "method ${method.name}${method.desc}"
        check(members.put(key, "access=${method.access}\n$body") == null) { "$key repeats" }
    }

    return members
}

private fun differences(
    expected: Map<String, String>,
    actual: Map<String, String>,
): List<String> {

    val differences = mutableListOf<String>()
    for (member in expected.keys - actual.keys) {
        differences += "$member is missing"
    }
    for (member in actual.keys - expected.keys) {
        differences += "$member is extra"
    }

    for ((member, expectedText) in expected) {
        val actualText = actual[member] ?: continue
        if (expectedText == actualText) {
            continue
        }
        val expectedLines = expectedText.lines()
        val actualLines = actualText.lines()
        val line = expectedLines.indices.firstOrNull { index -> index >= actualLines.size || expectedLines[index] != actualLines[index] } ?: expectedLines.size
        differences += "$member line $line: expected `${expectedLines.getOrNull(line)?.trim()}` actual `${actualLines.getOrNull(line)?.trim()}`"
    }

    return differences
}

private val PUSHED_INT = Regex("(?m)(?<= )(?:LDC|SIPUSH|BIPUSH) (-?\\d+)$")
private val ICONST = Regex("(?m)(?<= )ICONST_([0-5])$")
private val ICONST_M1 = Regex("(?m)(?<= )ICONST_M1$")
