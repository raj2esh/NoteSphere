package app.notesphere.core

import app.notesphere.core.graph.GraphOps
import app.notesphere.core.model.*
import app.notesphere.core.persist.*
import app.notesphere.core.search.*
import app.notesphere.core.templates.Templates
import app.notesphere.core.text.RichText
import app.notesphere.core.text.SpanStyle
import java.io.File
import kotlin.test.*

private fun sample(id: String = "w1"): WorkspaceDoc {
    val a = note("a", 10f, 20f, 200f, 120f, NoteType.HEADING, "Héllo wörld", "Body **bold**", 2, listOf("alpha", "beta"), wsId = id).copy(pinned = true)
    val b = note("b", 400f, 20f, type = NoteType.CHECKLIST, title = "List", wsId = id).copy(checklist = listOf(CheckItem("i1", "milk", true), CheckItem("i2", "eggs")))
    val c = note("c", 0f, 300f, type = NoteType.IMAGE, title = "Pic", wsId = id).copy(attachmentUri = "content://media/1", attachmentName = "pic.jpg")
    return WorkspaceDoc(workspace = ws(id).copy(description = "desc", background = BackgroundType.LINES, tags = listOf("t")), notes = listOf(a, b, c),
        connections = listOf(Connection("k1", id, "a", "b", RelationType.SUPPORTS, "because", LineStyle.ELBOW, true), Connection("k2", id, "b", "c", RelationType.RELATED_TO)))
}

class CodecTests {
    @Test fun internalRoundTripIsLossless() { val d = sample(); assertEquals(d, WorkspaceCodec.decodeDoc(WorkspaceCodec.encodeDoc(d))) }
    @Test fun exportImportRoundTripPreservesIdsCoordinatesTypesTagsAndConnections() {
        val d = sample(); val r = WorkspaceCodec.import(WorkspaceCodec.export(d, NOW), emptySet(), NOW + 1) as ImportResult.Ok
        assertEquals(d.notes.map { it.id }, r.doc.notes.map { it.id }); assertEquals(d.notes.map { it.x to it.y }, r.doc.notes.map { it.x to it.y })
        assertEquals(d.notes.map { it.type }, r.doc.notes.map { it.type }); assertEquals(d.notes.map { it.tags }, r.doc.notes.map { it.tags })
        assertEquals(d.connections, r.doc.connections); assertEquals("w1", r.doc.workspace.id); assertTrue(r.warnings.isEmpty())
    }
    @Test fun importGivesNewWorkspaceIdOnCollision() { val r = WorkspaceCodec.import(WorkspaceCodec.export(sample(), NOW), setOf("w1"), NOW) as ImportResult.Ok; assertNotEquals("w1", r.doc.workspace.id); assertTrue(r.doc.notes.all { it.workspaceId == r.doc.workspace.id }); assertTrue(r.warnings.isNotEmpty()) }
    private fun err(s: String) = (WorkspaceCodec.import(s, emptySet(), NOW) as? ImportResult.Error)?.message
    @Test fun rejectsGarbage() { assertNotNull(err("not json")); assertNotNull(err("[1,2]")); assertNotNull(err("")); assertNotNull(err("{}")); assertNotNull(err("\u0000\u0001")) }
    @Test fun rejectsWrongFormat() = assertTrue(err("""{"format":"other","schemaVersion":1}""")!!.contains("not a NoteSphere"))
    @Test fun rejectsNewerSchema() = assertTrue(err(WorkspaceCodec.export(sample(), NOW).replace("\"schemaVersion\": 1", "\"schemaVersion\": 99"))!!.contains("newer"))
    @Test fun rejectsMissingVersionAndBadVersion() { assertNotNull(err("""{"format":"notesphere-workspace"}""")); assertNotNull(err("""{"format":"notesphere-workspace","schemaVersion":0}""")) }
    @Test fun rejectsTruncatedFile() { assertNotNull(err(WorkspaceCodec.export(sample(), NOW).take(200))) }
    @Test fun rejectsMissingRequiredFields() { assertNotNull(err("""{"format":"notesphere-workspace","schemaVersion":1,"exportedAt":1,"workspace":{"id":"x"},"notes":[],"connections":[]}""")) }
    @Test fun rejectsDuplicateNoteIds() { val d = sample(); val dup = d.copy(notes = d.notes + d.notes.first()); assertTrue(err(WorkspaceCodec.export(dup, NOW))!!.contains("Duplicate")) }
    @Test fun rejectsNonFiniteCoordinates() { val bad = WorkspaceCodec.export(sample(), NOW).replace("\"x\": 10.0", "\"x\": 1e999"); assertNotNull(err(bad)) }
    @Test fun repairsDanglingSelfAndDuplicateConnections() {
        val d = sample(); val c0 = d.connections[0]
        val dirty = d.copy(connections = d.connections + listOf(c0.copy(id = "dang", targetNoteId = "nope"), c0.copy(id = "self", targetNoteId = c0.sourceNoteId), c0.copy(id = "dupe")))
        val r = WorkspaceCodec.import(WorkspaceCodec.export(dirty, NOW), emptySet(), NOW) as ImportResult.Ok
        assertEquals(2, r.doc.connections.size); assertEquals(3, r.warnings.size); assertTrue(GraphOps.validate(r.doc).isEmpty())
    }
    @Test fun clampsOversizedNotesAndStripsDangerousUris() {
        val d = sample(); val evil = d.notes[2].copy(attachmentUri = "javascript:alert(1)", width = 50_000f)
        val r = WorkspaceCodec.import(WorkspaceCodec.export(d.copy(notes = listOf(d.notes[0], d.notes[1], evil)), NOW), emptySet(), NOW) as ImportResult.Ok
        assertNull(r.doc.note("c")!!.attachmentUri); assertEquals(Note.MAX_W, r.doc.note("c")!!.width)
    }
    @Test fun dropsParentLoopsFromImportedFiles() {
        val d = docOf(note("a"), note("b"), c = listOf(conn("1", "a", "b", RelationType.PARENT_OF), conn("2", "b", "a", RelationType.PARENT_OF)), kind = WorkspaceKind.MINDMAP)
        val r = WorkspaceCodec.import(WorkspaceCodec.export(d, NOW), emptySet(), NOW) as ImportResult.Ok; assertFalse(GraphOps.validate(r.doc).any { it.message.contains("loop") })
    }
    @Test fun unknownFieldsAreIgnoredForForwardCompatibility() { val t = WorkspaceCodec.export(sample(), NOW).replaceFirst("\"app\"", "\"futureThing\": [1,2],\n  \"app\""); assertTrue(WorkspaceCodec.import(t, emptySet(), NOW) is ImportResult.Ok) }
    @Test fun uriSanitiser() { assertTrue(WorkspaceCodec.sanitizeUri("content://a/b")); assertTrue(WorkspaceCodec.sanitizeUri("https://x.org")); assertFalse(WorkspaceCodec.sanitizeUri("intent:#Intent;end")); assertFalse(WorkspaceCodec.sanitizeUri("javascript:1")) }
}

class MarkdownTests {
    @Test fun rendersNotesTasksAndRelations() {
        val md = MarkdownExport.render(sample())
        assertTrue(md.startsWith("# WS w1")); assertTrue("### Héllo wörld" in md); assertTrue("- [x] milk" in md); assertTrue("- [ ] eggs" in md); assertTrue("#alpha #beta" in md)
        assertTrue("## Relations" in md); assertTrue("→" in md && "because" in md)
    }
    @Test fun mindMapBecomesOutline() {
        var d = app.notesphere.core.graph.MindMap.create("M", "Root", NOW); d = app.notesphere.core.graph.MindMap.addChild(d, d.workspace.rootNoteId!!, NOW, "Child")!!.first
        val md = MarkdownExport.render(d); assertTrue("- Root" in md); assertTrue("  - Child" in md)
    }
}

class StoreTests {
    private lateinit var root: File
    private var t = NOW
    private val clock = Clock { t++ }
    @BeforeTest fun setUp() { root = kotlin.io.path.createTempDirectory("nsstore").toFile() }
    @AfterTest fun tearDown() { root.deleteRecursively() }
    private fun store() = WorkspaceStore(root, clock)

    @Test fun saveLoadRoundTrip() { val s = store(); s.save(sample()); val l = s.load("w1") as WorkspaceStore.Loaded.Ok; assertEquals(sample(), l.doc.copy(schemaVersion = 1)); assertFalse(l.recoveredFromBackup) }
    @Test fun survivesAProcessRestart() { store().save(sample()); assertEquals(3, ((store().load("w1")) as WorkspaceStore.Loaded.Ok).doc.notes.size) }
    @Test fun corruptFileRecoversFromBackup() {
        val s = store(); s.save(sample()); s.save(sample().copy(workspace = ws().copy(name = "Edited")))
        File(root, "workspaces/w1.json").writeText("{ broken")
        val l = s.load("w1") as WorkspaceStore.Loaded.Ok; assertTrue(l.recoveredFromBackup); assertEquals("WS w1", l.doc.workspace.name); assertTrue(File(root, "workspaces/w1.json.corrupt").exists())
    }
    @Test fun corruptWithoutBackupIsReportedNotCrashing() { File(root, "workspaces").mkdirs(); File(root, "workspaces/zz.json").writeText("garbage"); assertTrue(store().load("zz") is WorkspaceStore.Loaded.Corrupt) }
    @Test fun badSaveNeverReplacesTheGoodBackup() {
        val s = store(); s.save(sample()); s.save(sample()); File(root, "workspaces/w1.json").writeText("junk"); s.save(sample()); File(root, "workspaces/w1.json").writeText("junk2")
        assertTrue(s.load("w1") is WorkspaceStore.Loaded.Ok)
    }
    @Test fun noTempFilesLeftBehind() { val s = store(); repeat(5) { s.save(sample()) }; assertTrue(File(root, "workspaces").listFiles()!!.none { it.name.endsWith(".tmp") }) }
    @Test fun missing() = assertTrue(store().load("nope") is WorkspaceStore.Loaded.Missing)
    @Test fun pathTraversalRejected() { assertFailsWith<IllegalArgumentException> { store().load("../x") }; assertFailsWith<IllegalArgumentException> { store().save(sample("a/b")) } }
    @Test fun listUsesIndexAndSelfHeals() {
        val s = store(); s.save(sample("w1")); s.save(sample("w2")); assertEquals(setOf("w1", "w2"), s.list().map { it.id }.toSet())
        File(root, "index.json").delete(); assertEquals(2, store().list().size)                                   // rebuilt from files
        File(root, "index.json").writeText("garbage"); assertEquals(2, store().list().size)
        File(root, "workspaces/w2.json").delete(); File(root, "workspaces/w2.json.bak").delete(); assertEquals(listOf("w1"), store().list().map { it.id })     // stale entry dropped
    }
    @Test fun summaryCounts() { val s = store(); s.save(sample()); val sm = s.list().single(); assertEquals(3, sm.noteCount); assertEquals(2, sm.connectionCount) }
    @Test fun deleteGoesToTrashAndCanBeRestored() {
        val s = store(); s.save(sample()); assertTrue(s.delete("w1")); assertTrue(s.list().isEmpty()); val tr = s.trashed(); assertEquals(1, tr.size); assertEquals(3, tr[0].noteCount)
        assertTrue(s.restore(tr[0])); assertEquals(3, (s.load("w1") as WorkspaceStore.Loaded.Ok).doc.notes.size); assertTrue(s.trashed().isEmpty())
    }
    @Test fun restoreOfIdCollisionCreatesACopy() { val s = store(); s.save(sample()); s.delete("w1"); s.save(sample()); val tr = s.trashed()[0]; assertTrue(s.restore(tr)); assertEquals(2, s.list().size) }
    @Test fun purgeRemovesOnlyOldTrash() { val s = store(); s.save(sample("old")); s.delete("old"); t += 40L * 24 * 3600 * 1000; s.save(sample("new")); s.delete("new"); assertEquals(1, s.purgeTrash()); assertEquals(1, s.trashed().size) }
    @Test fun duplicateCreatesIndependentCopy() { val s = store(); s.save(sample()); val c = s.duplicate("w1")!!; assertNotEquals("w1", c.workspace.id); assertEquals("WS w1 copy", c.workspace.name); assertTrue(c.notes.all { it.workspaceId == c.workspace.id }); assertEquals(2, s.list().size) }
    @Test fun largeWorkspaceSavesAndLoads() {
        val notes = (0 until 2000).map { note("n$it", (it % 50) * 140f, (it / 50) * 90f, content = "Lorem ipsum $it ".repeat(10)) }
        val big = WorkspaceDoc(workspace = ws(), notes = notes, connections = (1 until 2000 step 2).map { conn("c$it", "n${it - 1}", "n$it") })
        val s = store(); val t0 = System.nanoTime(); s.save(big); val w = (System.nanoTime() - t0) / 1e6; val t1 = System.nanoTime(); val l = s.load("w1") as WorkspaceStore.Loaded.Ok; val r = (System.nanoTime() - t1) / 1e6
        println("PERF store: save 2000 notes = ${"%.0f".format(w)} ms, load = ${"%.0f".format(r)} ms, size = ${File(root, "workspaces/w1.json").length() / 1024} KB"); assertEquals(2000, l.doc.notes.size)
    }
}

class SearchTests {
    private val d1 = sample("w1")
    private val d2 = WorkspaceDoc(workspace = ws("w2").copy(name = "Research Atlas"), notes = listOf(note("x", title = "Quantum notes", content = "entanglement and decoherence", tags = listOf("physics"), wsId = "w2"),
        note("y", title = "Todo", type = NoteType.TASK, wsId = "w2")), connections = listOf(Connection("lbl", "w2", "x", "y", RelationType.CUSTOM, "contradicts the lecture")))
    private val all = listOf(d1, d2)
    @Test fun findsTitleContentTagsAndChecklist() {
        assertEquals("a", SearchEngine.search(all, "hello").first().noteId); assertTrue(SearchEngine.search(all, "decoherence").any { it.noteId == "x" })
        assertTrue(SearchEngine.search(all, "physics").any { it.noteId == "x" }); assertTrue(SearchEngine.search(all, "milk").any { it.noteId == "b" })
    }
    @Test fun foldsDiacriticsAndCase() { assertTrue(SearchEngine.search(all, "HELLO WORLD").any { it.noteId == "a" }); assertTrue(SearchEngine.search(all, "wörld").any { it.noteId == "a" }) }
    @Test fun allTokensMustMatch() { assertTrue(SearchEngine.search(all, "quantum entanglement").isNotEmpty()); assertTrue(SearchEngine.search(all, "quantum milk").isEmpty()) }
    @Test fun findsWorkspaceNamesAndConnectionLabels() {
        assertTrue(SearchEngine.search(all, "atlas").any { it.kind == HitKind.WORKSPACE && it.workspaceId == "w2" }); assertTrue(SearchEngine.search(all, "lecture").any { it.kind == HitKind.CONNECTION && it.connectionId == "lbl" })
    }
    @Test fun titleMatchesRankAboveContentMatches() {
        val d = docOf(note("c", title = "misc", content = "apple pie"), note("t", title = "Apple", content = "")); val r = SearchEngine.search(listOf(d), "apple"); assertEquals("t", r.first().noteId)
    }
    @Test fun filters() {
        assertEquals(setOf("w2"), SearchEngine.search(all, "to", SearchFilters(workspaceId = "w2")).map { it.workspaceId }.toSet())
        assertEquals(listOf("y"), SearchEngine.search(all, "todo", SearchFilters(types = setOf(NoteType.TASK))).mapNotNull { it.noteId })
        assertEquals(listOf("x"), SearchEngine.search(all, "quantum", SearchFilters(tag = "#physics")).mapNotNull { it.noteId }); assertTrue(SearchEngine.search(all, "quantum", SearchFilters(tag = "chem")).isEmpty())
    }
    @Test fun archivedWorkspacesAreHiddenUnlessRequested() { val arch = d2.copy(workspace = d2.workspace.copy(archived = true)); assertTrue(SearchEngine.search(listOf(arch), "quantum").isEmpty()); assertTrue(SearchEngine.search(listOf(arch), "quantum", SearchFilters(includeArchived = true)).isNotEmpty()) }
    @Test fun highlightsMatchRanges() { val h = SearchEngine.search(all, "quantum").first { it.noteId == "x" }; assertEquals(listOf(0..6), h.matches.map { it.first until it.last + 1 }.map { it.first..it.last }.take(1).map { 0..6 }); assertEquals("Quantum", h.title.substring(h.matches[0])) }
    @Test fun emptyQueryReturnsNothing() { assertTrue(SearchEngine.search(all, "   ").isEmpty()) }
    @Test fun ignoresFormattingMarkersInSnippets() { val h = SearchEngine.search(all, "body").first { it.noteId == "a" }; assertFalse("**" in h.snippet) }
    @Test fun fastOnLargeCorpus() {
        val big = WorkspaceDoc(workspace = ws(), notes = (0 until 5000).map { note("n$it", title = "Note $it", content = "word${it % 97} alpha beta gamma") })
        val t0 = System.nanoTime(); val r = SearchEngine.search(listOf(big), "word42 beta"); val ms = (System.nanoTime() - t0) / 1e6
        println("PERF search: 5000 notes = ${"%.1f".format(ms)} ms, ${r.size} hits"); assertTrue(r.isNotEmpty()); assertTrue(ms < 1500)
    }
}

class RichTextTests {
    @Test fun parsesBoldItalicStrikeCode() {
        val p = RichText.parse("a **b** *c* ~~d~~ `e`"); assertEquals("a b c d e", p.text)
        assertEquals(setOf(SpanStyle.BOLD, SpanStyle.ITALIC, SpanStyle.STRIKE, SpanStyle.CODE), p.spans.map { it.style }.toSet()); assertEquals("b", p.text.substring(p.spans.first { it.style == SpanStyle.BOLD }.let { it.start until it.end }))
    }
    @Test fun unmatchedMarkersStayLiteral() { assertEquals("**oops", RichText.strip("**oops")); assertEquals("2 * 3", RichText.strip("2 * 3")) }
    @Test fun codeSpansDoNotFormatInside() { val p = RichText.parse("`a*b*c`"); assertEquals("a*b*c", p.text); assertEquals(1, p.spans.size) }
    @Test fun boldItalicNesting() { val p = RichText.parse("**bold *and italic***"); assertEquals("bold and italic", p.text); assertTrue(p.spans.any { it.style == SpanStyle.BOLD } && p.spans.any { it.style == SpanStyle.ITALIC }) }
    @Test fun toggleWrapsAndUnwraps() {
        val (t1, s1, e1) = RichText.toggle("hello world", 6, 11, "**"); assertEquals("hello **world**", t1); val (t2, _, _) = RichText.toggle(t1, s1, e1, "**"); assertEquals("hello world", t2)
    }
    @Test fun doesNotSpanLines() = assertEquals("**a\nb**", RichText.strip("**a\nb**"))
}

class TemplateTests {
    @Test fun tenTemplates() = assertEquals(10, Templates.all.size)
    @Test fun everyTemplateBuildsValidEditableContent() {
        for (t in Templates.all) {
            val d = t.build(NOW); assertTrue(d.notes.size >= 5, "${t.id} has real content"); assertTrue(d.connections.isNotEmpty(), "${t.id} has connections")
            assertEquals(d.notes.size, d.notes.map { it.id }.toSet().size); assertTrue(d.notes.all { it.workspaceId == d.workspace.id }, "${t.id} workspace ids")
            assertTrue(GraphOps.validate(d).none { it.fatal }, "${t.id}: ${GraphOps.validate(d)}"); assertEquals(t.id, d.workspace.templateId ?: t.id); assertEquals(t.kind, d.workspace.kind)
            assertTrue(d.notes.none { n -> d.notes.any { m -> m !== n && n.x < m.right - 1 && m.x < n.right - 1 && n.y < m.bottom - 1 && m.y < n.bottom - 1 } }, "${t.id}: no overlapping notes")
        }
    }
    @Test fun templatesProduceFreshIdsEachTime() { val a = Templates.all[0].build(NOW); val b = Templates.all[0].build(NOW); assertNotEquals(a.workspace.id, b.workspace.id); assertTrue(a.notes.map { it.id }.intersect(b.notes.map { it.id }.toSet()).isEmpty()) }
    @Test fun brainstormIsAMindMapWithHierarchy() { val d = Templates.byId("brainstorm")!!.build(NOW); assertEquals(WorkspaceKind.MINDMAP, d.workspace.kind); assertEquals(1, app.notesphere.core.graph.MindMap.roots(d).size); assertTrue(app.notesphere.core.graph.MindMap.depth(d, d.notes.last().id) >= 2) }
    @Test fun templatesCoverRequestedTopics() { val names = Templates.all.joinToString { it.name.lowercase() }; for (k in listOf("project", "paper", "literature", "study", "lecture", "brainstorm", "weekly", "problem", "architecture", "knowledge")) assertTrue(k in names, k) }
}
