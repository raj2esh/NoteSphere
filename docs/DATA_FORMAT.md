# Data formats

## Storage layout (app-private)
```
files/data/index.json                   cached WorkspaceSummary[] (rebuilt automatically if missing/corrupt/stale)
files/data/workspaces/<id>.json         one WorkspaceDoc per workspace (+ <id>.json.bak, <id>.json.corrupt)
files/data/trash/<id>.<deletedAt>.json  deleted workspaces (purged after 30 days)
files/attachments/                      private copies — ONLY when a picker refuses a persistable URI grant
files/thumbs/<id>.png                   workspace thumbnails (derived, safe to delete)
```
Preferences (theme, defaults, recent searches, last workspace, onboarding flag) live in DataStore.

## Schema version
`schemaVersion` (currently **1**) is written in every file. A reader accepts `≤ current`, migrates through `WorkspaceCodec.migrate`, and rejects newer files with a clear message. Unknown fields are ignored (forward compatibility).

## WorkspaceDoc (internal storage)
```json
{ "schemaVersion": 1,
  "workspace": { "id", "name", "description", "createdAt", "updatedAt", "lastOpenedAt", "archived",
                 "background": "DOTS|LINES|SQUARES|PLAIN", "kind": "CANVAS|MINDMAP", "rootNoteId",
                 "settings": { "gridSize", "snapToGrid", "showGroups" }, "camX","camY","camScale", "tags", "templateId" },
  "notes": [ { "id","workspaceId","type":"TEXT|HEADING|CHECKLIST|TASK|CODE|QUOTE|IMAGE|LINK","title","content",
               "x","y","width","height","color","tags","pinned","createdAt","updatedAt",
               "checklist":[{"id","text","done"}],"done","attachmentUri","attachmentName","groupId","collapsed","language" } ],
  "connections": [ { "id","workspaceId","sourceNoteId","targetNoteId",
                     "relationType":"RELATED_TO|DEPENDS_ON|SUPPORTS|CONTRADICTS|PARENT_OF|REFERENCE_TO|CUSTOM",
                     "label","style":"CURVED|STRAIGHT|ELBOW|DASHED","directed","color" } ] }
```
Coordinates are world units (dp at 100 % zoom), `color` is a palette index 0–7, timestamps are epoch milliseconds. Mind-map hierarchy = `PARENT_OF` connections (source = parent).

## Export envelope (`.json`, shared outside the app)
```json
{ "format": "notesphere-workspace", "schemaVersion": 1, "exportedAt": 0, "app": "NoteSphere",
  "workspace": { … }, "notes": [ … ], "connections": [ … ] }
```
Exports preserve note ids, coordinates, types, tags and connection relationships exactly (verified by round-trip tests).

## Import validation (`WorkspaceCodec.import`, never throws)
Rejected with a message: not JSON / not an object, wrong `format`, missing/invalid/newer `schemaVersion`, missing required fields, > 20,000 notes or > 100,000 connections, > 64 MB, blank ids, **duplicate note ids**, non-finite coordinates, oversize text.
Repaired with a warning: connections to missing notes, self-connections, duplicate connections/ids, extra parents, parent loops (hierarchy links removed), out-of-range sizes (clamped), colours (clamped), attachment URIs that are not `content:`, `file:` or `http(s):` (dropped — no `javascript:`/`intent:` payloads). A workspace id that already exists is replaced by a fresh id.

## Other exports
* **Markdown**: workspace title/description; mind maps become an indented outline; canvases list notes top-to-bottom/left-to-right (headings, `- [ ]` tasks, checklists, fenced code, quotes, links, tags) followed by a *Relations* list.
* **PNG**: the whole canvas fitted to its content (long side ≤ 2400 px) in the current theme; for a mind map this is the mind-map image.
