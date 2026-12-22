package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.wasi.internal.Filetype

internal fun fakeDirectory(vararg children: Pair<String, FakeNode>): FakeDirectory {
    return FakeDirectory(linkedMapOf(*children))
}

internal fun fakeFile(content: String = ""): FakeFile {
    return FakeFile(content.encodeToByteArray())
}

internal fun fakeLink(target: String): FakeLink {
    return FakeLink(target)
}

internal sealed interface FakeNode {

    val type: Filetype

    val openHandles: Int
}

internal class FakeLink(
    val target: String,
) : FakeNode {

    override val type: Filetype = Filetype.SYMBOLIC_LINK

    override val openHandles: Int = 0
}
