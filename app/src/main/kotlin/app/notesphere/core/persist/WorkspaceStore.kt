package app.notesphere.core.persist

import app.notesphere.core.model.*
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.FileOutputStream

/**
 * One JSON file per workspace (`workspaces/<id>.json`) written atomically: temp file → fsync → rename, with the previous good
 * version kept as `.bak`. A crash can therefore never leave a half-written workspace, and a damaged file is recovered from
 * its backup. Deleting moves the file to `trash/` (restorable for 30 days). `index.json` caches summaries for the switcher.
 */
class WorkspaceStore(private val root: File, private val clock: Clock = Clock.System) {
    private val dir = File(root, "workspaces").also { it.mkdirs() }
    private val trash = File(root, "trash").also { it.mkdirs() }
    private val indexFile = File(root, "index.json")

    private fun file(id: String): File { require(id.isNotBlank() && !id.contains('/') && !id.contains("..")) { "bad id" }; return File(dir, "$id.json") }
    private fun bak(id: String) = File(dir, "$id.json.bak")

    sealed interface Loaded {
        data class Ok(val doc: WorkspaceDoc, val recoveredFromBackup: Boolean = false) : Loaded
        data class Missing(val id: String) : Loaded
        data class Corrupt(val id: String, val reason: String) : Loaded
    }

    @Synchronized fun save(doc: WorkspaceDoc) {
        val id = doc.workspace.id
        val f = file(id)
        atomicWrite(f, WorkspaceCodec.encodeDoc(doc), bak(id))
        updateIndex(doc)
    }

    @Synchronized private fun atomicWrite(target: File, text: String, backup: File?) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { it.write(text.toByteArray(Charsets.UTF_8)); it.flush(); it.fd.sync() }
        // keep the previous version as backup only if it is itself valid
        if (backup != null && target.exists() && runCatching { WorkspaceCodec.decodeDoc(target.readText()) }.isSuccess) target.copyTo(backup, overwrite = true)
        if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
    }

    @Synchronized fun load(id: String): Loaded {
        val f = file(id)
        if (!f.exists() && !bak(id).exists()) return Loaded.Missing(id)
        val first = runCatching { WorkspaceCodec.decodeDoc(f.readText()) }
        first.getOrNull()?.let { return Loaded.Ok(it) }
        val b = bak(id)
        if (b.exists()) runCatching { WorkspaceCodec.decodeDoc(b.readText()) }.getOrNull()?.let { rec ->
            if (f.exists()) f.copyTo(File(dir, "$id.json.corrupt"), overwrite = true)
            b.copyTo(f, overwrite = true); updateIndex(rec)
            return Loaded.Ok(rec, recoveredFromBackup = true)
        }
        return Loaded.Corrupt(id, first.exceptionOrNull()?.message ?: "unreadable")
    }

    fun summary(doc: WorkspaceDoc) = WorkspaceSummary(doc.workspace.id, doc.workspace.name, doc.workspace.description, doc.workspace.updatedAt, doc.workspace.lastOpenedAt,
        doc.notes.size, doc.connections.size, doc.workspace.archived, doc.workspace.kind, doc.workspace.createdAt)

    @Synchronized private fun readIndex(): MutableMap<String, WorkspaceSummary>? = runCatching {
        WorkspaceCodec.json.decodeFromString(ListSerializer(WorkspaceSummary.serializer()), indexFile.readText()).associateBy { it.id }.toMutableMap()
    }.getOrNull()

    @Synchronized private fun writeIndex(m: Map<String, WorkspaceSummary>) {
        runCatching { atomicWrite(indexFile, WorkspaceCodec.json.encodeToString(ListSerializer(WorkspaceSummary.serializer()), m.values.toList()), null) }
    }

    @Synchronized private fun updateIndex(doc: WorkspaceDoc) {
        val m = readIndex() ?: rebuildIndex()
        m[doc.workspace.id] = summary(doc); writeIndex(m)
    }

    @Synchronized private fun rebuildIndex(): MutableMap<String, WorkspaceSummary> {
        val m = LinkedHashMap<String, WorkspaceSummary>()
        dir.listFiles { f -> f.name.endsWith(".json") }?.forEach { f ->
            when (val l = load(f.name.removeSuffix(".json"))) { is Loaded.Ok -> m[l.doc.workspace.id] = summary(l.doc); else -> {} }
        }
        writeIndex(m); return m
    }

    /** Summaries of all (non-trashed) workspaces, newest-opened first. Self-heals if the index is missing or stale. */
    @Synchronized fun list(includeArchived: Boolean = true): List<WorkspaceSummary> {
        var m = readIndex() ?: rebuildIndex()
        val onDisk = dir.listFiles { f -> f.name.endsWith(".json") }?.map { it.name.removeSuffix(".json") }?.toSet().orEmpty()
        if (m.keys != onDisk) m = rebuildIndex()
        return m.values.filter { includeArchived || !it.archived }.sortedByDescending { maxOf(it.lastOpenedAt, it.updatedAt) }
    }

    fun allDocs(): List<WorkspaceDoc> = list().mapNotNull { (load(it.id) as? Loaded.Ok)?.doc }

    @Synchronized fun exists(id: String) = file(id).exists()

    /** Safe delete: moves the files into the trash instead of erasing them. */
    @Synchronized fun delete(id: String): Boolean {
        val f = file(id); if (!f.exists()) return false
        f.renameTo(File(trash, "$id.${clock.now()}.json")) || (f.copyTo(File(trash, "$id.${clock.now()}.json"), true).exists().also { f.delete() })
        bak(id).delete(); readIndex()?.let { it.remove(id); writeIndex(it) }
        return true
    }

    data class TrashItem(val id: String, val name: String, val deletedAt: Long, val noteCount: Int, val file: File)

    @Synchronized fun trashed(): List<TrashItem> = trash.listFiles { f -> f.name.endsWith(".json") }?.mapNotNull { f ->
        val parts = f.name.removeSuffix(".json").split('.'); val ts = parts.getOrNull(1)?.toLongOrNull() ?: f.lastModified()
        runCatching { WorkspaceCodec.decodeDoc(f.readText()) }.getOrNull()?.let { TrashItem(it.workspace.id, it.workspace.name, ts, it.notes.size, f) }
    }?.sortedByDescending { it.deletedAt }.orEmpty()

    @Synchronized fun restore(item: TrashItem): Boolean {
        val doc = runCatching { WorkspaceCodec.decodeDoc(item.file.readText()) }.getOrNull() ?: return false
        val restored = if (exists(doc.workspace.id)) doc.copy(workspace = doc.workspace.copy(id = newId(), name = doc.workspace.name + " (restored)"), notes = doc.notes.map { it.copy(workspaceId = "") }) else doc
        val fixed = restored.copy(notes = restored.notes.map { it.copy(workspaceId = restored.workspace.id) }, connections = restored.connections.map { it.copy(workspaceId = restored.workspace.id) })
        save(fixed); item.file.delete(); return true
    }

    @Synchronized fun purgeTrash(olderThanMs: Long = 30L * 24 * 3600 * 1000): Int {
        var n = 0; val cutoff = clock.now() - olderThanMs
        for (t in trashed()) if (t.deletedAt < cutoff && t.file.delete()) n++
        return n
    }

    fun duplicate(id: String): WorkspaceDoc? {
        val d = (load(id) as? Loaded.Ok)?.doc ?: return null
        val nid = newId(); val now = clock.now()
        val copy = d.copy(workspace = d.workspace.copy(id = nid, name = d.workspace.name + " copy", createdAt = now, updatedAt = now, lastOpenedAt = 0, archived = false),
            notes = d.notes.map { it.copy(workspaceId = nid) }, connections = d.connections.map { it.copy(workspaceId = nid) })
        save(copy); return copy
    }
}
