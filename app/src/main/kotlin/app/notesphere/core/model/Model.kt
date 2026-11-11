package app.notesphere.core.model

import kotlinx.serialization.Serializable

/** Current on-disk / export schema version. Bump when the format changes and add a migration in WorkspaceCodec. */
const val SCHEMA_VERSION = 1

@Serializable enum class NoteType(val label: String) {
    TEXT("Text"), HEADING("Heading"), CHECKLIST("Checklist"), TASK("Task"), CODE("Code"), QUOTE("Quote"), IMAGE("Image"), LINK("Link")
}

@Serializable enum class RelationType(val label: String, val directedByDefault: Boolean) {
    RELATED_TO("Related to", false), DEPENDS_ON("Depends on", true), SUPPORTS("Supports", true), CONTRADICTS("Contradicts", false),
    PARENT_OF("Parent of", true), REFERENCE_TO("Reference to", true), CUSTOM("Custom", false)
}

@Serializable enum class LineStyle(val label: String) { CURVED("Curved"), STRAIGHT("Straight"), ELBOW("Elbow"), DASHED("Dashed") }
@Serializable enum class BackgroundType(val label: String) { DOTS("Dots"), LINES("Lines"), SQUARES("Squares"), PLAIN("Plain") }
@Serializable enum class WorkspaceKind { CANVAS, MINDMAP }

@Serializable data class CheckItem(val id: String, val text: String, val done: Boolean = false)

/** All geometry is in *world units* (Float); the camera maps world → screen. */
@Serializable
data class Note(
    val id: String,
    val workspaceId: String,
    val type: NoteType = NoteType.TEXT,
    val title: String = "",
    val content: String = "",
    val x: Float, val y: Float,
    val width: Float = DEFAULT_W, val height: Float = DEFAULT_H,
    /** Index into the theme palette (0 = neutral). */
    val color: Int = 0,
    val tags: List<String> = emptyList(),
    val pinned: Boolean = false,
    val createdAt: Long, val updatedAt: Long,
    val checklist: List<CheckItem> = emptyList(),
    /** TASK notes: completion flag. */
    val done: Boolean = false,
    /** IMAGE/LINK notes: content/document URI (persisted SAF grant or app-private copy) or a web URL. */
    val attachmentUri: String? = null,
    val attachmentName: String? = null,
    /** Notes with the same non-null groupId move/select together. */
    val groupId: String? = null,
    /** Mind map: children of this node are hidden. */
    val collapsed: Boolean = false,
    val language: String? = null,
) {
    val right get() = x + width
    val bottom get() = y + height
    val cx get() = x + width / 2
    val cy get() = y + height / 2
    companion object { const val DEFAULT_W = 190f; const val DEFAULT_H = 110f; const val MIN_W = 90f; const val MIN_H = 56f; const val MAX_W = 1200f; const val MAX_H = 1200f }
}

@Serializable
data class Connection(
    val id: String,
    val workspaceId: String,
    val sourceNoteId: String,
    val targetNoteId: String,
    val relationType: RelationType = RelationType.RELATED_TO,
    val label: String = "",
    val style: LineStyle = LineStyle.CURVED,
    val directed: Boolean = relationType.directedByDefault,
    val color: Int = 0,
)

@Serializable
data class WorkspaceSettings(
    val gridSize: Float = 32f,
    val snapToGrid: Boolean = false,
    val showGroups: Boolean = true,
)

@Serializable
data class Workspace(
    val id: String,
    val name: String,
    val description: String = "",
    val createdAt: Long, val updatedAt: Long,
    val lastOpenedAt: Long = 0,
    val archived: Boolean = false,
    val background: BackgroundType = BackgroundType.DOTS,
    val kind: WorkspaceKind = WorkspaceKind.CANVAS,
    val rootNoteId: String? = null,
    val settings: WorkspaceSettings = WorkspaceSettings(),
    /** Last camera (restored when the workspace is reopened). */
    val camX: Float = 0f, val camY: Float = 0f, val camScale: Float = 1f,
    val tags: List<String> = emptyList(),
    val templateId: String? = null,
)

/** A whole workspace as stored in one JSON file. */
@Serializable
data class WorkspaceDoc(
    val schemaVersion: Int = SCHEMA_VERSION,
    val workspace: Workspace,
    val notes: List<Note> = emptyList(),
    val connections: List<Connection> = emptyList(),
) {
    fun note(id: String?) = if (id == null) null else notes.firstOrNull { it.id == id }
    fun connection(id: String) = connections.firstOrNull { it.id == id }
    val allTags: List<String> get() = (notes.flatMap { it.tags } + workspace.tags).distinct().sorted()
}

@Serializable
data class WorkspaceSummary(
    val id: String, val name: String, val description: String, val updatedAt: Long, val lastOpenedAt: Long,
    val noteCount: Int, val connectionCount: Int, val archived: Boolean, val kind: WorkspaceKind, val createdAt: Long,
)
