package io.github.yan233th.shiepknot.runtime

import androidx.annotation.MainThread
import io.github.yan233th.shiepknot.model.ConnectionConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** Activity and VpnService share a process. Observers never own or create the service. */
internal val tunnelState = TunnelState()

internal class TunnelState {
    private val current = MutableStateFlow(TunnelSnapshot(TunnelPhase.STOPPED, "", 0))
    val snapshots = current.asStateFlow()
    val log by lazy { RollingLog() }
    val logs = flow { emitAll(log.snapshots) }

    private var pending: ConnectionConfig? = null

    // Block new campus requests before Android delivers the start intent.
    @MainThread
    fun submit(config: ConnectionConfig, detail: String, start: () -> Unit) {
        val previous = current.value
        if (previous.phase != TunnelPhase.STOPPED && previous.phase != TunnelPhase.FAILED) return
        pending = config
        current.value = TunnelSnapshot(TunnelPhase.STARTING, detail, previous.sessionId + 1)
        try {
            start()
        } catch (error: RuntimeException) {
            pending = null
            current.value = previous
            throw error
        }
    }

    @MainThread
    fun consumeStart(): ConnectionConfig? = pending.also { pending = null }

    @MainThread
    fun publish(snapshot: TunnelSnapshot) {
        if (snapshot.sessionId == current.value.sessionId) current.value = snapshot
    }
}
