package io.github.yan233th.shiepknot.runtime

import io.github.yan233th.shiepknot.model.ConnectionConfig
import java.util.concurrent.atomic.AtomicReference

/**
 * One-shot in-memory handoff of a start request.
 * Avoids putting the password into Intent extras.
 */
object StartRequestHolder {
    private val pending = AtomicReference<ConnectionConfig?>()

    fun submit(config: ConnectionConfig, start: () -> Unit) {
        if (!pending.compareAndSet(null, config)) return
        try {
            start()
        } catch (error: RuntimeException) {
            pending.compareAndSet(config, null)
            throw error
        }
    }

    fun hasPending(): Boolean = pending.get() != null

    fun consume(): ConnectionConfig? = pending.getAndSet(null)
}
