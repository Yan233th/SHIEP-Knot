package io.github.yan233th.shiepknot.ui

internal fun timetableHeightPx(aspect: Float, viewportPx: Int, periods: Int, shortSidePx: Int): Int {
    // Show 9½ periods through 18:9, rising to 12½ at 22:10.
    val shortAspect = 16f / 9f
    val standardAspect = 2f
    val tallAspect = 2.2f
    val progress = ((aspect - standardAspect) / (tallAspect - standardAspect)).coerceIn(0f, 1f)
    val visiblePeriods = 9.5f + 3f * progress
    val target = (viewportPx * periods / visiblePeriods).toInt()
    // Keep rows usable in squat windows, using the same proportion as the time gutter in portrait.
    return if (aspect >= shortAspect) target else maxOf(target, periods * shortSidePx / 10)
}
