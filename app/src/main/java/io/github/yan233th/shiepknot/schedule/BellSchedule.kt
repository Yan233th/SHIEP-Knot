package io.github.yan233th.shiepknot.schedule

internal data class ClassPeriod(val start: String, val end: String)

// School bell times in period order, starting with period 1.
internal val bellSchedule = listOf(
    ClassPeriod("08:20", "09:05"),
    ClassPeriod("09:10", "09:55"),
    ClassPeriod("10:10", "10:55"),
    ClassPeriod("11:00", "11:45"),
    ClassPeriod("11:50", "12:30"),
    ClassPeriod("13:20", "14:05"),
    ClassPeriod("14:10", "14:55"),
    ClassPeriod("15:10", "15:55"),
    ClassPeriod("16:00", "16:45"),
    ClassPeriod("16:50", "17:30"),
    ClassPeriod("18:15", "19:00"),
    ClassPeriod("19:05", "19:50"),
    ClassPeriod("19:55", "20:35"),
)
