package com.sza.deviceinfo.data.local.snapshots

import android.content.Context
import com.sza.deviceinfo.core.snapshot.ReportSnapshot
import com.sza.deviceinfo.core.snapshot.SnapshotCodec
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The saved snapshots, one JSON file each in a private directory of the app (DEVINF-0111). The directory is inside
 * the app's own storage with backup off, and a snapshot holds the masked report only. At most [MAX_SNAPSHOTS] are
 * kept: a save beyond that is refused, never answered by deleting an older one, so the user decides what goes.
 */
class SnapshotStore(private val directory: File) {

    constructor(context: Context) : this(File(context.filesDir, DIRECTORY_NAME))

    /** Saved snapshots, newest first; a file that cannot be read is skipped, never thrown. */
    fun list(): List<ReportSnapshot> =
        files().mapNotNull { runCatching { SnapshotCodec.decode(it.readText()) }.getOrNull() }
            .sortedByDescending { it.createdAtMillis }

    fun count(): Int = files().size

    fun isFull(): Boolean = count() >= MAX_SNAPSHOTS

    fun load(id: String): ReportSnapshot? =
        fileFor(id)?.takeIf { it.isFile }?.let { runCatching { SnapshotCodec.decode(it.readText()) }.getOrNull() }

    /** The saved snapshot, built by [build] from its new id; null when the store is full or the write failed. */
    fun save(createdAtMillis: Long, build: (String) -> ReportSnapshot): ReportSnapshot? {
        if (isFull()) return null
        val id = newId(createdAtMillis)
        val snapshot = build(id)
        return if (write(snapshot)) snapshot else null
    }

    /** Rewrites the label of [id]; false when the snapshot is gone or the write failed. */
    fun rename(id: String, label: String): Boolean {
        val snapshot = load(id) ?: return false
        return write(snapshot.copy(label = label.trim()))
    }

    fun delete(id: String): Boolean = fileFor(id)?.let { it.isFile && it.delete() } ?: false

    private fun write(snapshot: ReportSnapshot): Boolean {
        val target = fileFor(snapshot.id) ?: return false
        return runCatching {
            directory.mkdirs()
            val temp = File(directory, "${snapshot.id}.tmp")
            temp.writeText(SnapshotCodec.encode(snapshot))
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }.isSuccess
    }

    private fun files(): List<File> =
        directory.listFiles { file -> file.isFile && file.name.endsWith(SUFFIX) && isValidId(file.name.removeSuffix(SUFFIX)) }
            .orEmpty().toList()

    /** Only a name this store wrote resolves, so an id can never walk out of the directory. */
    private fun fileFor(id: String): File? = if (isValidId(id)) File(directory, id + SUFFIX) else null

    private fun newId(createdAtMillis: Long): String {
        var candidate = "$ID_PREFIX$createdAtMillis"
        var n = 1
        while (File(directory, candidate + SUFFIX).exists()) candidate = "$ID_PREFIX${createdAtMillis}_${n++}"
        return candidate
    }

    companion object {
        const val MAX_SNAPSHOTS = 20
        const val DIRECTORY_NAME = "snapshots"
        private const val ID_PREFIX = "snap_"
        private const val SUFFIX = ".json"
        private val ID_PATTERN = Regex("^snap_\\d{1,19}(_\\d{1,4})?$")

        fun isValidId(id: String): Boolean = ID_PATTERN.matches(id)
    }
}
