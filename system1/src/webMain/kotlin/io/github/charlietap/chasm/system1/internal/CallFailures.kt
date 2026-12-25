package io.github.charlietap.chasm.system1.internal

import kotlin.js.JsAny

internal class CallFailures(
    private val session: Session,
) {

    var first: JsAny? = null
        private set

    private var nestedCallRefused = false

    fun noteNestedCall() {
        if (session.callInProgress) {
            nestedCallRefused = true
        }
    }

    fun record(
        failure: JsAny?,
        entered: Boolean,
    ) {

        first = first ?: failure
        if (entered && !nestedCallRefused) {
            session.endCall()
        }

        nestedCallRefused = false
    }

    fun forget() {
        first = null
    }
}
