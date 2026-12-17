package com.sza.deviceinfo.core.snapshot

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection

/**
 * A device report kept on the phone for a later comparison (DEVINF-0111). Pure data, no Android dependencies.
 *
 * [sections] are the report's sections as the screen shows them, so sensitive values are already masked
 * (`SystemInfoReport.sections`); the unmasked text is never stored. [volatileFields] are the
 * [VolatileFields.entry] keys of the live-changing rows in the language the snapshot was saved in, so the
 * "hide live-changing values" filter still works after the app language changes.
 */
data class ReportSnapshot(
    val id: String,
    val createdAtMillis: Long,
    val label: String,
    val androidRelease: String,
    val volatileFields: Set<String>,
    val sections: List<SystemInfoSection>,
)

/** JSON form of a [ReportSnapshot]; Gson tree API only, so the release shrinker has nothing to rename. */
object SnapshotCodec {

    const val FORMAT_VERSION = 1

    fun encode(snapshot: ReportSnapshot): String {
        val root = JsonObject()
        root.addProperty("version", FORMAT_VERSION)
        root.addProperty("id", snapshot.id)
        root.addProperty("createdAt", snapshot.createdAtMillis)
        root.addProperty("label", snapshot.label)
        root.addProperty("android", snapshot.androidRelease)
        root.add("volatile", JsonArray().also { array -> snapshot.volatileFields.sorted().forEach(array::add) })
        root.add(
            "sections",
            JsonArray().also { array ->
                snapshot.sections.forEach { section ->
                    val node = JsonObject()
                    node.addProperty("title", section.title)
                    section.group?.let { node.addProperty("group", it.key) }
                    node.add(
                        "fields",
                        JsonArray().also { fields ->
                            section.fields.forEach { (label, value) ->
                                fields.add(JsonArray().also { pair -> pair.add(label); pair.add(value) })
                            }
                        },
                    )
                    array.add(node)
                }
            },
        )
        return root.toString()
    }

    /** Null when [text] is not a readable snapshot of a known version; a damaged file never throws. */
    @Suppress("TooGenericExceptionCaught")
    fun decode(text: String): ReportSnapshot? = try {
        val root = JsonParser.parseString(text).asJsonObject
        if (root.get("version").asInt != FORMAT_VERSION) {
            null
        } else {
            ReportSnapshot(
                id = root.get("id").asString,
                createdAtMillis = root.get("createdAt").asLong,
                label = root.get("label").asString,
                androidRelease = root.get("android").asString,
                volatileFields = root.getAsJsonArray("volatile").map { it.asString }.toSet(),
                sections = root.getAsJsonArray("sections").map { element ->
                    val node = element.asJsonObject
                    val groupKey = node.get("group")?.asString
                    SystemInfoSection(
                        title = node.get("title").asString,
                        fields = node.getAsJsonArray("fields").map { pair ->
                            val cells = pair.asJsonArray
                            cells[0].asString to cells[1].asString
                        },
                        group = groupKey?.let { key -> SystemInfoGroup.entries.firstOrNull { it.key == key } },
                    )
                },
            )
        }
    } catch (e: Exception) {
        null
    }
}
