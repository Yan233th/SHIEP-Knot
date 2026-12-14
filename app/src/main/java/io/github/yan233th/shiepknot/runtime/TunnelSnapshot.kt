package io.github.yan233th.shiepknot.runtime

import java.net.Proxy

data class TunnelSnapshot(
    val phase: TunnelPhase,
    val detail: String,
    val logText: String,
    val sessionId: Long,
    private val pipelineProxy: Proxy? = null,
) {
    /** Null pauses new campus requests. NO_PROXY explicitly allows direct access. */
    val campusProxy: Proxy?
        get() = when (phase) {
            TunnelPhase.STOPPED, TunnelPhase.FAILED -> Proxy.NO_PROXY
            TunnelPhase.STARTING, TunnelPhase.STOPPING -> null
            TunnelPhase.RUNNING -> pipelineProxy
        }
}
