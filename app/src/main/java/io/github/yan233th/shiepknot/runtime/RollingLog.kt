package io.github.yan233th.shiepknot.runtime

/**
 * Bounded in-memory log. Oldest content is dropped when [maxChars] is exceeded.
 * Prefer whole-line cuts when a newline exists after the overflow point.
 */
class RollingLog(private val maxChars: Int = DEFAULT_MAX_CHARS) {
    init {
        require(maxChars > 0) { "maxChars must be positive" }
    }

    private val buffer = StringBuilder()

    @Synchronized
    fun clear() {
        buffer.setLength(0)
    }

    @Synchronized
    fun appendLine(line: String) {
        if (line.isEmpty()) return
        buffer.append(line)
        if (!line.endsWith('\n')) {
            buffer.append('\n')
        }
        trimToLimit()
    }

    @Synchronized
    fun appendRaw(chunk: String) {
        if (chunk.isEmpty()) return
        // Pipeline chunks must be concatenated as-is (may split mid-line / mid-ANSI).
        // Separation from app diagnostics relies on appendLine() ending with '\n'.
        if (chunk.length >= maxChars) {
            // Single huge chunk: keep the tail only (same idea as the prototype).
            buffer.setLength(0)
            buffer.append(chunk, chunk.length - maxChars, chunk.length)
            return
        }
        buffer.append(chunk)
        trimToLimit()
    }

    @Synchronized
    fun text(): String = buffer.toString()

    private fun trimToLimit() {
        if (buffer.length <= maxChars) return
        val overflow = buffer.length - maxChars
        var cut = overflow
        while (cut < buffer.length && buffer[cut] != '\n') {
            cut++
        }
        if (cut < buffer.length) {
            cut++ // drop the newline so the remainder starts on a full line
        } else {
            // No newline in the retained window — hard-cut at capacity.
            cut = overflow
        }
        buffer.delete(0, cut.coerceAtMost(buffer.length))
    }

    companion object {
        const val DEFAULT_MAX_CHARS = 64 * 1024
    }
}
