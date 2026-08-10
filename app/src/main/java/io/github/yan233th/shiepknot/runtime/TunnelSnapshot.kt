package io.github.yan233th.shiepknot.runtime

data class TunnelSnapshot(
    val phase: TunnelPhase,
    val detail: String,
    val logText: String,
    val sessionId: Long,
)
