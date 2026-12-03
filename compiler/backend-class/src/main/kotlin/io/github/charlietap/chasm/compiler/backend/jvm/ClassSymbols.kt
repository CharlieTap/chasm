package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.klaas.ClassType
import io.github.charlietap.klaas.CodeEmitter
import io.github.charlietap.klaas.FrameType
import io.github.charlietap.klaas.JvmField
import io.github.charlietap.klaas.JvmMethod
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.ReferenceType
import io.github.charlietap.klaas.ValueType

internal class ClassSymbols {

    private val methods = HashMap<MethodRef, JvmMethod>()
    private val interfaceMethods = HashMap<MethodRef, JvmMethod>()
    private val fields = HashMap<RuntimeField, JvmField>()
    private val types = HashMap<String, ReferenceType>()

    fun method(method: MethodRef): JvmMethod {
        return methods.getOrPut(method) {
            JvmMethod(type(method.owner), method.name, returnType(method.returns), *parameterTypes(method.parameters))
        }
    }

    fun interfaceMethod(method: MethodRef): JvmMethod {
        return interfaceMethods.getOrPut(method) {
            JvmMethod.ofInterface(type(method.owner), method.name, returnType(method.returns), *parameterTypes(method.parameters))
        }
    }

    fun field(field: RuntimeField): JvmField {
        return fields.getOrPut(field) {
            JvmField(classType(field.owner), field.name, valueType(field.descriptor))
        }
    }

    fun type(descriptor: String): ReferenceType {
        return types.getOrPut(descriptor) {
            if (descriptor[0] == '[') {
                valueType(descriptor.substring(1)).array()
            } else {
                ClassType(descriptor)
            }
        }
    }

    fun classType(descriptor: String): ClassType {
        return type(descriptor) as ClassType
    }

    fun frameType(
        code: CodeEmitter,
        descriptor: String,
    ): FrameType {
        return code.frameType(type(descriptor))
    }

    fun valueType(descriptor: String): ValueType {
        return when (descriptor) {
            "I" -> JvmType.Int
            "J" -> JvmType.Long
            "F" -> JvmType.Float
            "D" -> JvmType.Double
            "Z" -> JvmType.Boolean
            "B" -> JvmType.Byte
            "C" -> JvmType.Char
            "S" -> JvmType.Short
            else -> type(descriptor)
        }
    }

    private fun returnType(descriptor: String): JvmType {
        return if (descriptor == "V") JvmType.Void else valueType(descriptor)
    }

    private fun parameterTypes(descriptors: List<String>): Array<ValueType> {
        return Array(descriptors.size) { index -> valueType(descriptors[index]) }
    }
}
