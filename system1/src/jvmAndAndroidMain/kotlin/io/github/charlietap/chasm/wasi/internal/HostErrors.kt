package io.github.charlietap.chasm.wasi.internal

import java.io.IOException
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonReadableChannelException
import java.nio.channels.NonWritableChannelException
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.DirectoryIteratorException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemLoopException
import java.nio.file.InvalidPathException
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.nio.file.NotLinkException

internal inline fun completionOf(operation: () -> Long): Completion {
    return try {
        Completion(operation())
    } catch (exception: Exception) {
        Completion(exception.toErrno())
    }
}

internal inline fun errnoOf(operation: () -> Unit): Errno {
    return try {
        operation()
        Errno.SUCCESS
    } catch (exception: Exception) {
        exception.toErrno()
    }
}

internal inline fun <T> outcomeOf(operation: () -> T): Outcome<T> {
    return try {
        Value(operation())
    } catch (exception: Exception) {
        exception.toErrno()
    }
}

internal fun Exception.toErrno(): Errno {
    return when (this) {
        is NoSuchFileException -> Errno.NOENT
        is FileAlreadyExistsException -> Errno.EXIST
        is DirectoryNotEmptyException -> Errno.NOTEMPTY
        is NotDirectoryException -> Errno.NOTDIR
        is AccessDeniedException -> Errno.ACCES
        is FileSystemLoopException -> Errno.LOOP
        is NotLinkException -> Errno.INVAL
        is AtomicMoveNotSupportedException -> Errno.XDEV
        is ClosedChannelException -> Errno.BADF
        is NonReadableChannelException -> Errno.BADF
        is NonWritableChannelException -> Errno.BADF
        is InvalidPathException -> Errno.ILSEQ
        is UnsupportedOperationException -> Errno.NOTSUP
        is SecurityException -> Errno.ACCES
        is IllegalArgumentException -> Errno.INVAL
        is DirectoryIteratorException -> cause?.toErrno() ?: Errno.IO
        is IOException -> Errno.IO
        else -> throw this
    }
}
