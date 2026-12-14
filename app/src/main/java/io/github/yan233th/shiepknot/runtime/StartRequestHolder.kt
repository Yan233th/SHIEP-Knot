package io.github.yan233th.shiepknot.runtime

import io.github.yan233th.shiepknot.model.ConnectionConfig

/**
 * One-shot in-memory handoff of a start request.
 * Avoids putting the password into Intent extras.
 */
object StartRequestHolder {
    private val lock = Any()
    private var pending: ConnectionConfig? = null

    fun put(config: ConnectionConfig) {
        synchronized(lock) {
            pending = config
        }
    }

    fun hasPending(): Boolean = synchronized(lock) { pending != null }

    fun consume(): ConnectionConfig? {
        synchronized(lock) {
            val value = pending
            pending = null
            return value
        }
    }

    fun clear() {
        synchronized(lock) {
            pending = null
        }
    }
}
