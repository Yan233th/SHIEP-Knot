package io.github.yan233th.shiepknot.ui

internal fun timetableHeightPx(aspect: Float, viewportPx: Int, periods: Int, shortSidePx: Int): Int {
    // Portrait targets: 9½ periods at 16:9, 10½ at 18:9, and 12½ at 22:10.
    val shortAspect = 16f / 9f
    val middleAspect = 2f
    val tallAspect = 2.2f
    val visiblePeriods = if (aspect <= middleAspect) {
        9.5f + ((aspect - shortAspect) / (middleAspect - shortAspect)).coerceIn(0f, 1f)
    } else {
        10.5f + 2f * ((aspect - middleAspect) / (tallAspect - middleAspect)).coerceIn(0f, 1f)
    }
    val target = (viewportPx * periods / visiblePeriods).toInt()
    // Keep rows usable in squat windows, using the same proportion as the time gutter in portrait.
    return if (aspect >= shortAspect) target else maxOf(target, periods * shortSidePx / 10)
}
