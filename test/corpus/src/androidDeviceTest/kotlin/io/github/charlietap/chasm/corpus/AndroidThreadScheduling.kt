package io.github.charlietap.chasm.corpus

import android.os.Process

class AndroidThreadScheduling : CurrentThreadScheduling {

    override fun raisePriority() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
    }

    override fun priority(): Int {
        return Process.getThreadPriority(Process.myTid())
    }
}
