package io.github.yan233th.shiepknot.ui

internal fun timetableHeightPx(aspect: Float, viewportPx: Int, periods: Int, shortSidePx: Int): Int {
    // In portrait, show 9½ periods at 16:9 and 12½ at the reference screen's 22:10.
    val shortAspect = 16f / 9f
    val tallAspect = 22f / 10f
    val progress = ((aspect - shortAspect) / (tallAspect - shortAspect)).coerceIn(0f, 1f)
    val visiblePeriods = 9.5f + 3f * progress
    val target = (viewportPx * periods / visiblePeriods).toInt()
    // Keep rows usable in squat windows, using the same proportion as the time gutter in portrait.
    return if (aspect >= shortAspect) target else maxOf(target, periods * shortSidePx / 10)
}
