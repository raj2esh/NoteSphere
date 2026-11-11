package app.notesphere

import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.notesphere.core.model.*
import app.notesphere.core.persist.*
import app.notesphere.core.templates.Templates
import app.notesphere.ui.AppViewModel
import app.notesphere.ui.canvas.DocIndex
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.graphics.asAndroidBitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Headless on-device integration tests (real storage, real ContentResolver, real bitmap decoding). */
@RunWith(AndroidJUnit4::class)
class IntegrationTests {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun store(name: String) = WorkspaceStore(File(ctx.filesDir, "it-$name").also { it.deleteRecursively() })
    private fun big(n: Int, id: String = "big"): WorkspaceDoc {
        val notes = (0 until n).map { Note("n$it", id, NoteType.values()[it % 5], "Note $it", "content $it ".repeat(8), (it % 50) * 230f, (it / 50) * 150f, 190f, 110f, it % 8, createdAt = NOW, updatedAt = NOW) }
        return WorkspaceDoc(workspace = Workspace(id, "Big $n", createdAt = NOW, updatedAt = NOW), notes = notes, connections = (1 until n step 2).map { Connection("c$it", id, "n${it - 1}", "n$it", RelationType.RELATED_TO) })
    }

    @Test fun workspaceCreationAndReopeningOnDevice() {
        val s = store("reopen"); val d = Templates.all[0].build(NOW); s.save(d)
        val again = (WorkspaceStore(File(ctx.filesDir, "it-reopen")).load(d.workspace.id) as WorkspaceStore.Loaded.Ok).doc          // fresh instance = after process restart
        assertEquals(d.notes.map { it.id }, again.notes.map { it.id }); assertEquals(d.connections, again.connections); assertEquals(1, s.list().size)
    }

    @Test fun autosaveAndRecoveryAfterAKilledWrite() {
        val s = store("recover"); val d = big(50); s.save(d); s.save(d.copy(workspace = d.workspace.copy(name = "v2")))
        File(ctx.filesDir, "it-recover/workspaces/big.json").writeText("{\"truncated\": ")                                                         // simulate a kill mid-write of the main file
        val r = WorkspaceStore(File(ctx.filesDir, "it-recover")).load("big") as WorkspaceStore.Loaded.Ok
        assertTrue(r.recoveredFromBackup); assertEquals(50, r.doc.notes.size)
    }

    @Test fun exportImportRoundTripThroughRealFiles() {
        val d = Templates.byId("software-architecture")!!.build(NOW)
        val f = File(ctx.cacheDir, "rt.json").apply { writeText(WorkspaceCodec.export(d, NOW)) }
        val text = ctx.contentResolver.openInputStream(Uri.fromFile(f))!!.use { it.readBytes().decodeToString() }
        val r = WorkspaceCodec.import(text, emptySet(), NOW) as ImportResult.Ok
        assertEquals(d.notes.map { Triple(it.id, it.x, it.type) }, r.doc.notes.map { Triple(it.id, it.x, it.type) }); assertEquals(d.connections.map { it.id to it.relationType }, r.doc.connections.map { it.id to it.relationType })
    }

    @Test fun viewModelImportRejectsGarbageAndAcceptsExports() = runBlocking {
        val napp = ctx.applicationContext as NoteSphereApp
        val vm = androidx.lifecycle.ViewModelProvider(androidx.lifecycle.ViewModelStore().let { object : androidx.lifecycle.ViewModelStoreOwner { override val viewModelStore = it } }, androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(napp))[AppViewModel::class.java]
        val bad = File(ctx.cacheDir, "bad.json").apply { writeText("{\"hello\": 1}") }
        assertTrue(vm.importFrom(Uri.fromFile(bad)) is ImportResult.Error)
        val trunc = File(ctx.cacheDir, "trunc.json").apply { writeText(WorkspaceCodec.export(big(10), NOW).take(300)) }
        assertTrue(vm.importFrom(Uri.fromFile(trunc)) is ImportResult.Error)
        val ok = File(ctx.cacheDir, "ok.json").apply { writeText(WorkspaceCodec.export(big(10, "imp"), NOW)) }
        val r = vm.importFrom(Uri.fromFile(ok)); assertTrue(r is ImportResult.Ok); napp.container.store.delete((r as ImportResult.Ok).doc.workspace.id)
        assertTrue(vm.importFrom(Uri.fromFile(File("/nonexistent/x.json"))) is ImportResult.Error)
    }

    @Test fun attachmentUriHandling() = runBlocking {
        val napp = ctx.applicationContext as NoteSphereApp
        val vm = androidx.lifecycle.ViewModelProvider(androidx.lifecycle.ViewModelStore().let { object : androidx.lifecycle.ViewModelStoreOwner { override val viewModelStore = it } }, androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(napp))[AppViewModel::class.java]
        // file:// URIs are referenced in place (no copy)
        val f = File(ctx.cacheDir, "pic.png").apply { writeBytes(java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(40, 30, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()) }
        val (u1, copied1) = vm.persistOrCopy(Uri.fromFile(f), "pic.png"); assertFalse(copied1); assertEquals(Uri.fromFile(f).toString(), u1)
        // a provider URI that refuses persistable grants falls back to a private copy that really contains the bytes
        val cache = File(ctx.cacheDir, "exports").also { it.mkdirs() }; val g = File(cache, "doc.bin").apply { writeBytes(ByteArray(2048) { it.toByte() }) }
        val content = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", g)
        val (u2, copied2) = vm.persistOrCopy(content, "doc.bin"); assertTrue("fallback copy", copied2); assertEquals(2048L, File(Uri.parse(u2).path!!).length())
        File(Uri.parse(u2).path!!).delete()
        // image decoding is bounded and works from a content URI
        val img = (ctx.applicationContext as NoteSphereApp).container.images
        img.request(Uri.fromFile(f).toString()); Thread.sleep(800); assertNotNull(img.peek(Uri.fromFile(f).toString())); assertTrue(img.sizeBytes < 20 * 1024 * 1024)
        img.request("content://nope/x"); Thread.sleep(500); assertTrue(img.hasFailed("content://nope/x"))
    }

    @Test fun largeWorkspaceLoadingAndIndexing() {
        for (n in listOf(100, 500, 1000, 2000)) {
            val s = store("large$n"); val d = big(n); val t0 = System.nanoTime(); s.save(d); val saveMs = (System.nanoTime() - t0) / 1e6
            val t1 = System.nanoTime(); val l = (s.load("big") as WorkspaceStore.Loaded.Ok).doc; val loadMs = (System.nanoTime() - t1) / 1e6
            val t2 = System.nanoTime(); val idx = DocIndex.build(l); val idxMs = (System.nanoTime() - t2) / 1e6
            val t3 = System.nanoTime(); repeat(200) { idx.visible(app.notesphere.core.canvas.Rect(0f, 0f, 1200f, 900f)) }; val visMs = (System.nanoTime() - t3) / 1e6 / 200
            android.util.Log.i("PERF", "notes=$n save=${"%.0f".format(saveMs)}ms load=${"%.0f".format(loadMs)}ms index=${"%.1f".format(idxMs)}ms visibleQuery=${"%.3f".format(visMs)}ms size=${File(ctx.filesDir, "it-large$n/workspaces/big.json").length() / 1024}KB")
            assertEquals(n, l.notes.size); assertTrue("index build < 100ms for $n: $idxMs", idxMs < 100)
        }
    }

    @Test fun pngExportRendersAWorkspace() = runBlocking {
        val napp = ctx.applicationContext as NoteSphereApp
        val vm = androidx.lifecycle.ViewModelProvider(androidx.lifecycle.ViewModelStore().let { object : androidx.lifecycle.ViewModelStoreOwner { override val viewModelStore = it } }, androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(napp))[AppViewModel::class.java]
        val d = Templates.byId("project-planning")!!.build(NOW)
        val bmp = vm.renderBitmap(DocIndex.build(d), app.notesphere.ui.theme.NsColors.Light, 900, 600)
        val px = bmp.asAndroidBitmap()
        val distinct = HashSet<Int>(); for (x in 0 until px.width step 7) for (y in 0 until px.height step 7) distinct.add(px.getPixel(x, y))
        assertTrue("rendered content has many colours: ${distinct.size}", distinct.size > 12)
    }

    @Test fun trashRestoreOnDevice() {
        val s = store("trash"); s.save(big(5, "t1")); s.delete("t1"); assertEquals(1, s.trashed().size); assertTrue(s.restore(s.trashed()[0])); assertEquals(5, (s.load("t1") as WorkspaceStore.Loaded.Ok).doc.notes.size)
    }
}
