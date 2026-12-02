package io.github.charlietap.chasm.compiler.backend.abi

import io.github.charlietap.chasm.compiler.backend.analysis.memoryAccessMethods
import io.github.charlietap.chasm.compiler.backend.analysis.runtimeCatalogue
import java.io.File
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuntimeAbiTest {

    private val catalogue = runtimeCatalogue()

    private val rulesText = File(System.getProperty("user.dir"), "../../runtime-compiled/consumer-rules.pro").readText()

    @Test
    fun `every runtime name declared in the abi files is in the catalogue and every catalogued name is declared`() {

        val declaredMethods = declared<MethodRef>().toSet()
        val declaredFields = declared<RuntimeField>().toSet()
        val cataloguedMethods = (catalogue.methods + catalogue.constructors + catalogue.platformMethods).toSet()
        val derivedMethods = (memoryAccessMethods() + platformFills()).toSet()

        assertEquals(emptyList(), (declaredMethods - cataloguedMethods).map(MethodRef::toString))
        assertEquals(emptyList(), (cataloguedMethods - declaredMethods - derivedMethods).map(MethodRef::toString))
        assertEquals(emptyList(), (declaredFields - catalogue.fields.toSet()).map(::describe))
        assertEquals(emptyList(), (catalogue.fields.toSet() - declaredFields).map(::describe))
    }

    @Test
    fun `every catalogued class loads and every catalogued member resolves publicly with its descriptor`() {

        val unresolved = ArrayList<String>()
        unresolved += catalogue.classes.filter { owner -> runCatching { load(owner) }.isFailure }
        unresolved += (catalogue.methods + catalogue.platformMethods).filter { method -> resolve(method) == null }.map(MethodRef::toString)
        unresolved += catalogue.constructors.filter { constructor -> resolveConstructor(constructor) == null }.map(MethodRef::toString)
        unresolved += catalogue.fields.filter { field -> resolveField(field) == null }.map(::describe)

        assertEquals(emptyList(), unresolved)
    }

    @Test
    fun `only accessors of runtime objects are instance methods`() {

        val instanceOwners = setOf(UNSAFE_TYPE, BYTE_BUFFER_TYPE, CODE_INSTALLATION, OBJECT_ENTRY, COMPILED_MODULE, DECLARATIONS_BUILDER_TYPE)

        (catalogue.methods + catalogue.platformMethods).forEach { method ->
            val resolved = checkNotNull(resolve(method)) { method.toString() }
            assertEquals(method.owner !in instanceOwners, Modifier.isStatic(resolved.modifiers), method.toString())
        }
    }

    @Test
    fun `every catalogued runtime name is kept by the consumer rules once compiled code is loaded`() {

        assertEquals(emptyList(), unkept(ConsumerRules(rulesText)))
    }

    @Test
    fun `a field rule naming the wrong type does not keep the field`() {

        val wrongType = rulesText.replace("public java.lang.Object byteBuffer;", "public java.nio.ByteBuffer byteBuffer;")

        assertTrue("$MEMORY_INSTANCE->byteBuffer:Ljava/lang/Object;" in unkept(ConsumerRules(wrongType)))
    }

    @Test
    fun `a static wildcard rule does not keep instance members`() {

        val rules = ConsumerRules(GUARD + "\n-keep,includedescriptorclasses class io.github.charlietap.chasm.runtime.compiled.CodeInstallation { public static *; }")
        val accessor = catalogue.methods.first { method -> method.owner == CODE_INSTALLATION }

        assertFalse(rules.keeps(member(accessor)))
    }

    @Test
    fun `a class named only in a kept member's descriptor is kept only when the rule includes descriptor classes`() {

        val accessor = catalogue.methods.first { method -> method.owner == CODE_INSTALLATION && MEMORY_INSTANCE in method.descriptor }
        val keeping = ConsumerRules(GUARD + "\n-keep,includedescriptorclasses class io.github.charlietap.chasm.runtime.compiled.CodeInstallation { public *; }")
        val notKeeping = ConsumerRules(GUARD + "\n-keep class io.github.charlietap.chasm.runtime.compiled.CodeInstallation { public *; }")

        assertTrue(notKeeping.keeps(member(accessor)))
        assertTrue(keeping.keepsThroughDescriptor(MEMORY_INSTANCE, listOf(member(accessor))))
        assertFalse(notKeeping.keepsThroughDescriptor(MEMORY_INSTANCE, listOf(member(accessor))))
    }

    private fun unkept(rules: ConsumerRules): List<String> {

        val members = catalogue.methods.map(::member) + catalogue.constructors.map(::member) + catalogue.fields.map(::member)
        val keptMembers = members.filter(rules::keeps)
        val unkept = ArrayList<String>()

        unkept += catalogue.classes.filter { owner -> !rules.keepsClass(owner) && !rules.keepsThroughDescriptor(owner, keptMembers) }
        unkept += members.filterNot(rules::keeps).map(RuntimeMember::toString)
        unkept += catalogue.fullyExposedClasses.filterNot { owner -> rules.keepsEveryPublicMember(owner) }
        unkept += catalogue.fullyExposedPackages.filterNot { prefix -> rules.keepsPackage(prefix) }

        return unkept
    }

    private fun member(method: MethodRef): RuntimeMember {

        val constructor = method.name == CONSTRUCTOR
        val static = !constructor && Modifier.isStatic(checkNotNull(resolve(method)) { method.toString() }.modifiers)

        return RuntimeMember(method.owner, method.name, method.descriptor, isField = false, isStatic = static)
    }

    private fun member(field: RuntimeField): RuntimeMember {

        val static = Modifier.isStatic(checkNotNull(resolveField(field)) { describe(field) }.modifiers)

        return RuntimeMember(field.owner, field.name, field.descriptor, isField = true, isStatic = static)
    }

    private inline fun <reified T> declared(): List<T> {
        return listOf(RUNTIME_ABI, INSTALLATION).flatMap { file ->
            Class.forName(file).declaredFields
                .filter { field -> Modifier.isStatic(field.modifiers) && field.type == T::class.java }
                .map { field -> field.apply { isAccessible = true }.get(null) as T }
        }
    }

    private fun load(owner: String): Class<*> {
        return Class.forName(binaryName(owner), false, javaClass.classLoader)
    }

    private fun resolve(method: MethodRef): java.lang.reflect.Method? {
        return load(method.owner).methods.singleOrNull { candidate ->
            candidate.name == method.name && descriptor(candidate.parameterTypes, candidate.returnType) == method.descriptor
        }
    }

    private fun resolveConstructor(constructor: MethodRef): java.lang.reflect.Constructor<*>? {
        return load(constructor.owner).constructors.singleOrNull { candidate ->
            descriptor(candidate.parameterTypes, Void.TYPE) == constructor.descriptor
        }
    }

    private fun resolveField(field: RuntimeField): java.lang.reflect.Field? {
        return runCatching { load(field.owner).getField(field.name) }.getOrNull()
            ?.takeIf { resolved -> Modifier.isPublic(resolved.modifiers) && descriptor(resolved.type) == field.descriptor }
    }

    private fun describe(field: RuntimeField): String {
        return "${field.owner}->${field.name}:${field.descriptor}"
    }

    private fun descriptor(
        parameters: Array<Class<*>>,
        returns: Class<*>,
    ): String {
        return parameters.joinToString("", "(", ")") { parameter -> descriptor(parameter) } + descriptor(returns)
    }

    private fun descriptor(type: Class<*>): String {
        return when {
            type == Void.TYPE -> "V"
            type == Integer.TYPE -> "I"
            type == java.lang.Long.TYPE -> "J"
            type == java.lang.Float.TYPE -> "F"
            type == java.lang.Double.TYPE -> "D"
            type == java.lang.Boolean.TYPE -> "Z"
            type == java.lang.Byte.TYPE -> "B"
            type == java.lang.Short.TYPE -> "S"
            type == Character.TYPE -> "C"
            type.isArray -> type.name.replace('.', '/')
            else -> "L" + type.name.replace('.', '/') + ";"
        }
    }

    private companion object {
        const val RUNTIME_ABI = "io.github.charlietap.chasm.compiler.backend.abi.RuntimeAbiKt"
        const val INSTALLATION = "io.github.charlietap.chasm.compiler.backend.abi.InstallationKt"
        const val CONSTRUCTOR = "<init>"
        const val GUARD = "-if class io.github.charlietap.chasm.compiled.internal.RuntimeLoadedCode"
    }
}

private data class RuntimeMember(
    val owner: String,
    val name: String,
    val descriptor: String,
    val isField: Boolean,
    val isStatic: Boolean,
) {
    override fun toString(): String {
        return "$owner->$name:$descriptor"
    }
}

private class ConsumerRules(text: String) {

    private val rules: List<KeepRule> = parse(text)

    fun keepsClass(owner: String): Boolean {
        val name = javaName(owner)
        return rules.any { rule -> rule.matches(name) }
    }

    fun keeps(member: RuntimeMember): Boolean {
        val name = javaName(member.owner)
        return rules.any { rule -> rule.keepsMembers && rule.matches(name) && rule.keeps(member) }
    }

    fun keepsThroughDescriptor(
        owner: String,
        members: List<RuntimeMember>,
    ): Boolean {
        return rules.any { rule ->
            rule.includesDescriptorClasses && rule.keepsMembers && members.any { member ->
                owner in member.descriptor && rule.matches(javaName(member.owner)) && rule.keeps(member)
            }
        }
    }

    fun keepsEveryPublicMember(owner: String): Boolean {
        val name = javaName(owner)
        return rules.any { rule -> rule.keepsMembers && rule.matches(name) && rule.keepsEveryPublicMember() }
    }

    fun keepsPackage(prefix: String): Boolean {
        val probe = javaName(prefix) + "Probe"
        return rules.any { rule -> rule.keepsMembers && rule.matches(probe) }
    }

    private fun javaName(owner: String): String {
        return owner.removePrefix("L").removeSuffix(";").replace('/', '.')
    }

    private fun parse(text: String): List<KeepRule> {

        val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        val parsed = ArrayList<KeepRule>()

        lines.forEachIndexed { index, line ->
            val guarded = index > 0 && lines[index - 1].startsWith("-if ") && lines[index - 1].endsWith(RUNTIME_LOADED_CODE)
            if (!guarded) {
                return@forEachIndexed
            }
            val match = RULE.matchEntire(line) ?: return@forEachIndexed
            val options = match.groupValues[1].split(',')
            val keepsMembers = options.first() == "-keep"
            val members = match.groupValues[4].split(';').map(String::trim).filter(String::isNotEmpty).map(::MemberSpec)
            parsed += KeepRule(pattern(match.groupValues[3]), keepsMembers, INCLUDE_DESCRIPTOR_CLASSES in options, members)
        }

        return parsed
    }

    private fun pattern(name: String): Regex {
        val escaped = name.replace(".", "\\.").replace("**", "\u0000").replace("*", "[^.]*").replace("\u0000", ".*")
        return Regex(escaped)
    }

    private companion object {
        const val RUNTIME_LOADED_CODE = "io.github.charlietap.chasm.compiled.internal.RuntimeLoadedCode"
        const val INCLUDE_DESCRIPTOR_CLASSES = "includedescriptorclasses"
        val RULE = Regex("""(-keep\S*)\s+(class|interface)\s+(\S+)\s*(?:\{(.*)\})?""")
    }
}

private class KeepRule(
    private val pattern: Regex,
    val keepsMembers: Boolean,
    val includesDescriptorClasses: Boolean,
    private val members: List<MemberSpec>,
) {

    fun matches(name: String): Boolean {
        return pattern.matches(name)
    }

    fun keeps(member: RuntimeMember): Boolean {
        return members.any { spec -> spec.matches(member) }
    }

    fun keepsEveryPublicMember(): Boolean {
        return members.any { spec -> spec.coversEveryPublicMember() }
    }
}

private class MemberSpec(text: String) {

    private val words = text.substringBefore('(').split(' ').filter(String::isNotEmpty)
    private val modifiers = words.filter { word -> word in MODIFIERS }.toSet()
    private val parts = words.filterNot { word -> word in MODIFIERS }
    private val isMethod = '(' in text
    private val arguments = text.substringAfter('(', "").substringBefore(')')

    fun matches(member: RuntimeMember): Boolean {

        if (STATIC in modifiers && !member.isStatic) {
            return false
        }

        return when {
            parts == listOf(WILDCARD) -> true
            parts == listOf(FIELDS) -> member.isField
            parts == listOf(CONSTRUCTOR) -> member.name == CONSTRUCTOR && argumentsMatch(member)
            isMethod && parts.size == 2 -> !member.isField && member.name == parts[1] && typeMatches(parts[0], member.descriptor.substringAfter(')')) && argumentsMatch(member)
            !isMethod && parts.size == 2 -> member.isField && member.name == parts[1] && typeMatches(parts[0], member.descriptor)
            else -> false
        }
    }

    fun coversEveryPublicMember(): Boolean {
        return STATIC !in modifiers && parts == listOf(WILDCARD)
    }

    private fun argumentsMatch(member: RuntimeMember): Boolean {
        return arguments == ANY_ARGUMENTS || javaArguments(member.descriptor) == arguments.split(',').map(String::trim).filter(String::isNotEmpty)
    }

    private fun typeMatches(
        type: String,
        descriptor: String,
    ): Boolean {
        return type == ANY_TYPE || javaType(descriptor) == type
    }

    private fun javaArguments(descriptor: String): List<String> {

        val types = ArrayList<String>()
        var index = 1
        while (descriptor[index] != ')') {
            val start = index
            while (descriptor[index] == '[') {
                index++
            }
            if (descriptor[index] == 'L') {
                index = descriptor.indexOf(';', index)
            }
            index++
            types += javaType(descriptor.substring(start, index))
        }

        return types
    }

    private fun javaType(descriptor: String): String {
        return when {
            descriptor.startsWith("[") -> javaType(descriptor.substring(1)) + "[]"
            descriptor.startsWith("L") -> descriptor.removePrefix("L").removeSuffix(";").replace('/', '.')
            else -> PRIMITIVES.getValue(descriptor)
        }
    }

    private companion object {
        const val STATIC = "static"
        const val WILDCARD = "*"
        const val FIELDS = "<fields>"
        const val CONSTRUCTOR = "<init>"
        const val ANY_ARGUMENTS = "..."
        const val ANY_TYPE = "***"
        val MODIFIERS = setOf("public", "private", "protected", STATIC, "final")
        val PRIMITIVES = mapOf("V" to "void", "I" to "int", "J" to "long", "F" to "float", "D" to "double", "Z" to "boolean", "B" to "byte", "S" to "short", "C" to "char")
    }
}
