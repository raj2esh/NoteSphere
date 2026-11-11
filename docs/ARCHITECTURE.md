# NoteSphere architecture

Single-module Android app, Kotlin + Jetpack Compose, **no backend, no account, no INTERNET permission**.
The code is split into packages with a strict dependency direction: `core.*` (pure Kotlin, JVM-testable) ← `ui.*` (Compose + Android).

```
app.notesphere
├─ core/
│  ├─ model/       Workspace, Note, Connection, WorkspaceDoc, enums, schema version
│  ├─ canvas/      Camera (world↔screen, zoom/pan/fit), SpatialIndex (grid hash), ConnectionGeometry (shared by render + hit-test)
│  ├─ doc/         DocOps — every edit is a pure function WorkspaceDoc → WorkspaceDoc
│  ├─ graph/       GraphOps (validation, neighbourhood, shortest path, components) and MindMap (layout, reparent, collapse)
│  ├─ history/     UndoStack (snapshot steps, gesture coalescing)
│  ├─ search/      SearchEngine (diacritic-folding, multi-token, ranked, highlighted)
│  ├─ text/        RichText (inline **bold** *italic* ~~strike~~ `code`)
│  ├─ persist/     WorkspaceStore (atomic JSON files, backup, trash, index), WorkspaceCodec (export/import validation), MarkdownExport
│  └─ templates/   10 templates built through a small DSL
├─ data/           SettingsRepository (DataStore preferences only)
└─ ui/
   ├─ AppViewModel      the single controller: workspace lifecycle, autosave, selection, undo, search, explore, import/export
   ├─ canvas/           CanvasRenderer (one DrawScope renderer), CanvasView (gesture engine), DocIndex, ImageStore
   ├─ theme/            Galaxy (dark) / Paper (light) palettes
   ├─ Controls.kt       top bar, bottom cluster, contextual bar, radial menu, minimap
   └─ panels/           note/connection editors, switcher, search, templates, settings, graph explorer, export, onboarding
```

## Canvas engine
* **Coordinates.** World space is in dp (1 unit = 1 dp at zoom 100 %). `Camera(tx, ty, scale)` maps `screen = world·scale + t`. All edits keep the world point under the fingers fixed (`zoomAround`), so notes never drift while zooming; note positions are stored only in world space. 2,000 zoom in/out cycles drift < 0.2 dp (unit-tested).
* **Rendering.** `CanvasRenderer.drawWorkspace` draws background grid → group frames → connections → notes → overlays inside one `withTransform { translate; scale }`, so text is laid out *once in world units* (the `TextMeasurer` cache stays valid while panning/zooming) and strokes are divided by the scale to stay a constant number of screen pixels. Level-of-detail: below 30 % zoom text is skipped, below 14 % notes are plain blocks.
* **Culling & hit-testing.** `SpatialIndex` (uniform grid hash, 256-unit cells) answers viewport and point queries without scanning all notes (2,000 notes: 5 ms build, 0.02 ms per viewport query). Connections are culled by their endpoints' bounding boxes; curve hit-testing uses the same polyline that is drawn.
* **Drag performance.** While a note is dragged the index is *shared/stale* (rebuilt only when the gesture ends); dragged ids are always drawn, and edits are absolute-from-start (`moveNotesTo`) so a drag is one coalesced undo step with no accumulated error.
* **Same renderer everywhere.** The live canvas, workspace thumbnails, template previews and PNG export all call the same `drawWorkspace` (export draws into an `ImageBitmap` via `CanvasDrawScope`).

## Gesture engine (`CanvasView`)
One hand-written `awaitEachGesture` handler decides at pointer-down what was hit (priority: resize handle → connect handle → mind-map chevron → note → connection → empty) and then interprets the stream: 1-finger pan (+fling), 2-finger pinch/pan, note drag (starts on first move past touch-slop; selects the note), resize, connect-drag (to a note → link, to empty space → new connected note), long-press (radial menu), tap (select; tap a selected note → editor; checkbox hit-zones toggle in place), double-tap (empty → new note, or zoom, configurable; note → editor), marquee in selection mode, mind-map drop-to-reparent with target highlight.
*Spec conflict resolved:* "double-tap empty canvas to create a note" and "double-tap to zoom into an area" cannot both be the default, so creating a note is the default and **Settings → Double-tap on empty canvas → Zoom in** swaps it; zoom is also available through pinch, the −/+ buttons and the minimap.

## State, undo and persistence
* `AppViewModel` holds `doc` (immutable `WorkspaceDoc`), `index`, `camera` as Compose state; the camera is read only in the draw phase so panning never recomposes UI.
* Every edit goes through `edit(label, key, f)` → `UndoStack.record` (snapshot before/after; same `key` = coalesced). Undo/redo = snapshot swap.
* **Autosave:** discrete edits save ~60 ms later, continuous edits (typing, drags, sliders) after 450 ms, plus a synchronous flush on `ON_PAUSE`/`ON_STOP` and `onCleared`. Writes are atomic (temp file → fsync → rename; previous good copy kept as `.bak`; a damaged main file is restored from it). A failed save keeps the document dirty, shows an error and retries — edits are never silently dropped.
* **Delete is safe:** workspaces move to `trash/` for 30 days (restorable, with an Undo snackbar).
* The camera is stored in the workspace so reopening lands where you left off.

## Mind maps are canvases
A mind map is ordinary notes plus `PARENT_OF` connections (`WorkspaceKind.MINDMAP` only changes UI/auto-layout). Hence "convert to canvas" just flips the kind — nothing is lost — and every graph feature works on mind maps. Layout is a tidy-tree (subtree heights, parent centred on children, collapsed branches take no space); `GraphOps.canConnect` enforces single parent and no loops.

## Accessibility
Every control has a content description and ≥ 48 dp target; the radial menu has a permanently visible twin (the contextual bar); colours always have names/descriptions; selection is shown by outline + handles, not colour alone; the canvas exposes a summary description. Rendered notes themselves are drawn pixels, so TalkBack users edit notes through the editor sheet and search, not by exploring the canvas node-by-node (documented limitation).
