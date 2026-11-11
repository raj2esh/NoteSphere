package app.notesphere.core.persist

import app.notesphere.core.graph.GraphOps
import app.notesphere.core.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** Envelope for files shared outside the app. `format` guards against importing arbitrary JSON. */
@Serializable
data class ExportEnvelope(
    val format: String = FORMAT,
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAt: Long,
    val app: String = "NoteSphere",
    val workspace: Workspace,
    val notes: List<Note>,
    val connections: List<Connection>,
) { companion object { const val FORMAT = "notesphere-workspace" } }

sealed interface ImportResult {
    data class Ok(val doc: WorkspaceDoc, val warnings: List<String>) : ImportResult
    data class Error(val message: String) : ImportResult
}

object WorkspaceCodec {
    const val MAX_NOTES = 20_000
    const val MAX_CONNECTIONS = 100_000
    const val MAX_BYTES = 64L * 1024 * 1024
    private const val MAX_FIELD = 200_000

    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false; coerceInputValues = true }
    private val pretty = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true; coerceInputValues = true }

    // ---- internal storage format (a WorkspaceDoc)
    fun encodeDoc(doc: WorkspaceDoc): String = json.encodeToString(WorkspaceDoc.serializer(), doc.copy(schemaVersion = SCHEMA_VERSION))
    fun decodeDoc(text: String): WorkspaceDoc {
        val d = json.decodeFromString(WorkspaceDoc.serializer(), text)
        require(d.schemaVersion <= SCHEMA_VERSION) { "Workspace was saved by a newer NoteSphere (schema ${d.schemaVersion})" }
        require(d.workspace.id.isNotBlank()) { "Workspace has no id" }
        return migrate(d)
    }
    /** Hook for future schema migrations (v1 is current, so identity). */
    private fun migrate(d: WorkspaceDoc): WorkspaceDoc = d

    // ---- export / import
    fun export(doc: WorkspaceDoc, now: Long): String =
        pretty.encodeToString(ExportEnvelope.serializer(), ExportEnvelope(exportedAt = now, workspace = doc.workspace, notes = doc.notes, connections = doc.connections))

    /**
     * Parse and validate untrusted JSON. Never throws. Structural problems → [ImportResult.Error]; repairable problems
     * (dangling/duplicate connections, out-of-range sizes) are fixed and reported as warnings.
     */
    fun import(text: String, existingWorkspaceIds: Set<String>, now: Long): ImportResult {
        if (text.length > MAX_BYTES) return ImportResult.Error("File is too large to import.")
        val root = try { json.parseToJsonElement(text) } catch (e: Exception) { return ImportResult.Error("Not a valid JSON file.") }
        val obj = root as? JsonObject ?: return ImportResult.Error("Unexpected file structure (expected a JSON object).")
        val format = (obj["format"] as? JsonPrimitive)?.contentOrNull
        if (format != ExportEnvelope.FORMAT) return ImportResult.Error("This is not a NoteSphere workspace export.")
        val version = (obj["schemaVersion"] as? JsonPrimitive)?.intOrNull ?: return ImportResult.Error("Missing schemaVersion.")
        if (version < 1) return ImportResult.Error("Invalid schemaVersion $version.")
        if (version > SCHEMA_VERSION) return ImportResult.Error("This file was exported by a newer NoteSphere (schema $version). Update the app to import it.")
        val env = try { json.decodeFromJsonElement(ExportEnvelope.serializer(), obj) } catch (e: Exception) { return ImportResult.Error("The file is damaged or incomplete: ${e.message?.take(120)}") }
        if (env.notes.size > MAX_NOTES) return ImportResult.Error("Too many notes (${env.notes.size}; limit $MAX_NOTES).")
        if (env.connections.size > MAX_CONNECTIONS) return ImportResult.Error("Too many connections.")
        if (env.workspace.id.isBlank()) return ImportResult.Error("The workspace has no id.")

        val warnings = ArrayList<String>()
        val wsId = if (env.workspace.id in existingWorkspaceIds) newId().also { warnings += "A workspace with the same id exists; imported as a new workspace." } else env.workspace.id
        val seenIds = HashSet<String>(); val notes = ArrayList<Note>()
        for (n in env.notes) {
            if (n.id.isBlank()) return ImportResult.Error("A note has no id.")
            if (!seenIds.add(n.id)) return ImportResult.Error("Duplicate note id “${n.id}”.")
            if (!n.x.isFinite() || !n.y.isFinite() || !n.width.isFinite() || !n.height.isFinite()) return ImportResult.Error("Note “${n.id}” has invalid coordinates.")
            if (n.title.length > MAX_FIELD || n.content.length > MAX_FIELD) return ImportResult.Error("Note “${n.id}” is too large.")
            val w = n.width.coerceIn(Note.MIN_W, Note.MAX_W); val h = n.height.coerceIn(Note.MIN_H, Note.MAX_H)
            if (w != n.width || h != n.height) warnings += "Resized note “${n.title.ifBlank { n.id }}” to valid bounds."
            notes += n.copy(workspaceId = wsId, width = w, height = h, color = n.color.coerceIn(0, 15), attachmentUri = n.attachmentUri?.takeIf { sanitizeUri(it) })
        }
        val conns = ArrayList<Connection>(); val cids = HashSet<String>(); val pairs = HashSet<String>()
        for (c in env.connections) {
            if (c.sourceNoteId !in seenIds || c.targetNoteId !in seenIds) { warnings += "Dropped a connection to a missing note."; continue }
            if (c.sourceNoteId == c.targetNoteId) { warnings += "Dropped a self-connection."; continue }
            if (!cids.add(c.id)) { warnings += "Dropped a connection with a duplicate id."; continue }
            if (!pairs.add("${c.sourceNoteId}>${c.targetNoteId}>${c.relationType}")) { warnings += "Dropped a duplicate connection."; continue }
            conns += c.copy(workspaceId = wsId)
        }
        // multiple parents / loops would break mind-map layout: keep the first parent, drop the rest
        val parented = HashSet<String>(); val fixed = ArrayList<Connection>()
        for (c in conns) { if (c.relationType == RelationType.PARENT_OF && !parented.add(c.targetNoteId)) { warnings += "Dropped an extra parent link."; continue }; fixed += c }
        var doc = WorkspaceDoc(SCHEMA_VERSION, env.workspace.copy(id = wsId, updatedAt = now, lastOpenedAt = 0, archived = false), notes, fixed)
        if (GraphOps.validate(doc).any { it.message.contains("loop") }) {
            doc = doc.copy(connections = doc.connections.filterNot { it.relationType == RelationType.PARENT_OF }, workspace = doc.workspace.copy(kind = WorkspaceKind.CANVAS))
            warnings += "The hierarchy contained a loop; parent links were removed."
        }
        return ImportResult.Ok(doc, warnings)
    }

    /** Only content:, file: (app-private) and http(s) references are kept — no javascript:/intent: payloads from imported files. */
    fun sanitizeUri(u: String): Boolean = u.startsWith("content://") || u.startsWith("file://") || u.startsWith("https://") || u.startsWith("http://")
}
