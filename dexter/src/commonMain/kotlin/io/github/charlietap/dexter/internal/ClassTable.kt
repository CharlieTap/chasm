package io.github.charlietap.dexter.internal

import io.github.charlietap.dexter.DexType

internal class ClassTable {

    var count = 0
        private set
    var type = IntArray(16)
        private set
    var access = IntArray(16)
        private set
    var superclass = IntArray(16)
        private set
    var interfaceStart = IntArray(16)
        private set
    var interfaceCount = IntArray(16)
        private set
    var interfaces = IntArray(16)
        private set

    var sourceFile = IntArray(16)
        private set
    private var interfacesSize = 0

    var memberCount = 0
        private set
    var memberClass = IntArray(64)
        private set

    var memberList = IntArray(64)
        private set
    var memberIndex = IntArray(64)
        private set
    var memberAccess = IntArray(64)
        private set

    var memberCode = IntArray(64)
        private set

    val classDefined = Bits()
    val fieldDefined = Bits()
    val methodDefined = Bits()

    fun clear() {
        count = 0
        interfacesSize = 0
        memberCount = 0
        classDefined.clear()
        fieldDefined.clear()
        methodDefined.clear()
    }

    fun addClass(
        typeIndex: Int,
        flags: Int,
        superIndex: Int,
        interfaceIndices: IntArray,
        interfaceSize: Int,
        source: Int,
    ): Int {
        val start = reserveInterfaces(interfaceSize)
        interfaceIndices.copyInto(interfaces, start, 0, interfaceSize)
        return appendClass(typeIndex, flags, superIndex, start, interfaceSize, source)
    }

    private fun reserveInterfaces(
        size: Int,
    ): Int {

        val start = interfacesSize
        if (start + size > interfaces.size) {
            interfaces = interfaces.grown(start + size)
        }

        interfacesSize = start + size
        return start
    }

    private fun appendClass(
        typeIndex: Int,
        flags: Int,
        superIndex: Int,
        start: Int,
        interfaceSize: Int,
        source: Int,
    ): Int {
        val index = count
        if (index == type.size) {
            type = type.grown(index + 1)
            access = access.grown(index + 1)
            superclass = superclass.grown(index + 1)
            interfaceStart = interfaceStart.grown(index + 1)
            interfaceCount = interfaceCount.grown(index + 1)
            sourceFile = sourceFile.grown(index + 1)
        }
        type[index] = typeIndex
        access[index] = flags
        superclass[index] = superIndex
        interfaceStart[index] = start
        interfaceCount[index] = interfaceSize
        sourceFile[index] = source
        count = index + 1
        return index
    }

    fun addMember(
        classIndex: Int,
        list: Int,
        index: Int,
        flags: Int,
        code: Int,
    ) {
        val member = memberCount
        if (member == memberClass.size) {
            memberClass = memberClass.grown(member + 1)
            memberList = memberList.grown(member + 1)
            memberIndex = memberIndex.grown(member + 1)
            memberAccess = memberAccess.grown(member + 1)
            memberCode = memberCode.grown(member + 1)
        }
        memberClass[member] = classIndex
        memberList[member] = list
        memberIndex[member] = index
        memberAccess[member] = flags
        memberCode[member] = code
        memberCount = member + 1
    }

    fun detach(): DetachedClasses {
        return DetachedClasses(
            type = type.copyOf(count),
            access = access.copyOf(count),
            superclass = superclass.copyOf(count),
            interfaceStart = interfaceStart.copyOf(count),
            interfaceCount = interfaceCount.copyOf(count),
            interfaces = interfaces.copyOf(interfacesSize),
            sourceFile = sourceFile.copyOf(count),
            memberClass = memberClass.copyOf(memberCount),
            memberList = memberList.copyOf(memberCount),
            memberIndex = memberIndex.copyOf(memberCount),
            memberAccess = memberAccess.copyOf(memberCount),
            memberCode = memberCode.copyOf(memberCount),
        )
    }

    fun firstDefined(
        detached: DetachedClasses,
        types: Array<DexType>,
        pools: Pools,
    ): Int {
        for (index in detached.type.indices) {
            val typeIndex = pools.findType(types[detached.type[index]])
            if (typeIndex >= 0 && classDefined[typeIndex]) return index
        }
        return -1
    }

    fun add(
        detached: DetachedClasses,
        maps: Array<IntArray>,
        recordBase: Int,
    ) {

        val typeMap = maps[Pools.KIND_TYPE]
        val stringMap = maps[Pools.KIND_STRING]
        val fieldMap = maps[Pools.KIND_FIELD]
        val methodMap = maps[Pools.KIND_METHOD]

        val faces = detached.interfaces
        val interfaceBase = reserveInterfaces(faces.size)
        for (face in faces.indices) interfaces[interfaceBase + face] = typeMap[faces[face]]

        val classBase = count
        for (index in detached.type.indices) {
            val typeIndex = typeMap[detached.type[index]]
            val source = detached.sourceFile[index]
            appendClass(
                typeIndex = typeIndex,
                flags = detached.access[index],
                superIndex = typeMap[detached.superclass[index]],
                start = interfaceBase + detached.interfaceStart[index],
                interfaceSize = detached.interfaceCount[index],
                source = if (source == NO_SOURCE) NO_SOURCE else stringMap[source],
            )
            classDefined.set(typeIndex)
        }

        for (member in detached.memberClass.indices) {
            val list = detached.memberList[member]
            val code = detached.memberCode[member]
            val isField = isFieldList(list)
            val index = if (isField) fieldMap[detached.memberIndex[member]] else methodMap[detached.memberIndex[member]]
            addMember(
                classIndex = classBase + detached.memberClass[member],
                list = list,
                index = index,
                flags = detached.memberAccess[member],
                code = if (code == NO_CODE) NO_CODE else recordBase + code,
            )
            if (isField) {
                fieldDefined.set(index)
            } else {
                methodDefined.set(index)
            }
        }
    }

    companion object {
        const val NO_CODE = -1
        const val NO_SOURCE = -1
        const val LIST_STATIC_FIELDS = 0
        const val LIST_INSTANCE_FIELDS = 1
        const val LIST_DIRECT_METHODS = 2
        const val LIST_VIRTUAL_METHODS = 3
        const val LIST_COUNT = 4

        fun isFieldList(
            list: Int,
        ): Boolean {
            return list < LIST_DIRECT_METHODS
        }
    }
}

internal class DetachedClasses(
    val type: IntArray,
    val access: IntArray,
    val superclass: IntArray,
    val interfaceStart: IntArray,
    val interfaceCount: IntArray,
    val interfaces: IntArray,
    val sourceFile: IntArray,
    val memberClass: IntArray,
    val memberList: IntArray,
    val memberIndex: IntArray,
    val memberAccess: IntArray,
    val memberCode: IntArray,
)
