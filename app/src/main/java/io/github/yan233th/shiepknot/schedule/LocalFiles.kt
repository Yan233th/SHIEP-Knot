package io.github.yan233th.shiepknot.schedule

import java.nio.file.Files
import java.nio.file.Path

internal enum class CampusData(val folder: String) : SyncSource {
    Calendars("calendar"),
    Classrooms("rooms"),
}

internal data class CampusUsage(val data: CampusData, val count: Int, val bytes: Long)

// Include indexes and the room inventory in the size, but count only years or semesters.
internal fun Path.usage(data: CampusData): CampusUsage? {
    if (Files.notExists(this)) return null
    var count = 0
    var bytes = 0L
    Files.walk(this).use { paths ->
        paths.filter { Files.isRegularFile(it) }.forEach { file ->
            bytes += Files.size(file)
            val name = file.fileName.toString()
            if (name.endsWith(".json") && name != "index.json" && name != "inventory.json") count++
        }
    }
    return CampusUsage(data, count, bytes)
}

// Only called for a single owned data category or account. Files.walk does not follow links.
internal fun Path.deleteDataDirectory() {
    if (Files.notExists(this)) return
    Files.walk(this).use { paths ->
        paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
    }
}
