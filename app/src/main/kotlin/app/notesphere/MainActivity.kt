package app.notesphere

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import app.notesphere.core.model.WorkspaceKind
import app.notesphere.core.persist.ImportResult
import app.notesphere.ui.*
import app.notesphere.ui.canvas.CanvasView
import app.notesphere.ui.panels.*
import app.notesphere.ui.theme.LocalNs
import app.notesphere.ui.theme.NoteSphereTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private var viewUri by mutableStateOf<Uri?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (intent?.action == Intent.ACTION_VIEW) viewUri = intent.data
        setContent { NoteSphereRoot(viewUri) { viewUri = null } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); if (intent.action == Intent.ACTION_VIEW) viewUri = intent.data }
}

@Composable
private fun NoteSphereRoot(viewUri: Uri?, onViewHandled: () -> Unit) {
    val vm: AppViewModel = viewModel()
    val s by vm.settings.collectAsState()
    // debug-only hooks used by scripts/perf.sh: --ei stress N  (generate a workspace)  --es perf label  (run the scripted sweep)
    if (BuildConfig.DEBUG) {
        val act = androidx.compose.ui.platform.LocalContext.current as? Activity
        LaunchedEffect(Unit) {
            val n = act?.intent?.getIntExtra("stress", 0) ?: 0; val label = act?.intent?.getStringExtra("perf")
            if (n > 0) vm.generateStress(n)
            if (label != null) { kotlinx.coroutines.delay(if (n > 0) 6000 else 1500); vm.perfScript(label) }
        }
    }
    NoteSphereTheme(s.theme) { Root(vm, viewUri, onViewHandled) }
}

@Composable
private fun Root(vm: AppViewModel, viewUri: Uri?, onViewHandled: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val c = LocalNs.current; val s by vm.settings.collectAsState(); val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var imageTarget by remember { mutableStateOf<String?>(null) }; var fileTarget by remember { mutableStateOf<String?>(null) }
    var importReport by remember { mutableStateOf<ImportResult.Ok?>(null) }
    var pendingExport by remember { mutableStateOf<ExportKind?>(null) }

    LaunchedEffect(Unit) { vm.messages.collect { m -> val r = snack.showSnackbar(m.text, m.action, duration = if (m.action != null) SnackbarDuration.Long else SnackbarDuration.Short); if (r == SnackbarResult.ActionPerformed) m.onAction?.invoke() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.flush() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.flush() }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> val t = imageTarget; imageTarget = null; if (uri != null) { if (t == null) vm.addImageNoteFromUri(uri) else vm.attachImage(t, uri) } }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> val t = fileTarget; fileTarget = null; if (uri != null && t != null) vm.attachFile(t, uri) }
    fun doImport(uri: Uri) = scope.launch { when (val r = vm.importFrom(uri)) { is ImportResult.Ok -> { vm.afterImport(r); if (r.warnings.isNotEmpty()) importReport = r else snack.showSnackbar("Imported “${r.doc.workspace.name}” · ${r.doc.notes.size} notes") }; is ImportResult.Error -> snack.showSnackbar(r.message) } }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) doImport(uri) }
    LaunchedEffect(viewUri) { viewUri?.let { doImport(it); onViewHandled() } }
    LaunchedEffect(vm.pendingImagePick) { if (vm.pendingImagePick) { vm.pendingImagePick = false; imageTarget = null; pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }

    suspend fun bytesFor(k: ExportKind): ByteArray? = when (k) { ExportKind.JSON -> vm.exportJson()?.toByteArray(); ExportKind.MARKDOWN -> vm.exportMarkdown()?.toByteArray(); ExportKind.PNG -> vm.exportPng() }
    fun saveTo(uri: Uri?, k: ExportKind?) { if (uri == null || k == null) return; scope.launch { val b = bytesFor(k); if (b == null) snack.showSnackbar("Nothing to export."); else try { ctx.contentResolver.openOutputStream(uri)?.use { it.write(b) }; snack.showSnackbar("Saved ${k.ext.uppercase()} file") } catch (e: Exception) { snack.showSnackbar("Couldn't save: ${e.message}") } } }
    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { saveTo(it, ExportKind.JSON) }
    val saveMd = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { saveTo(it, ExportKind.MARKDOWN) }
    val savePng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { saveTo(it, ExportKind.PNG) }

    val actions = remember(vm) {
        Actions(
            pickImageFor = { id -> imageTarget = id; pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            pickFileFor = { id -> fileTarget = id; pickFile.launch(arrayOf("*/*")) },
            importWorkspace = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
            saveExport = { k -> when (k) { ExportKind.JSON -> saveJson.launch(vm.suggestedName("json")); ExportKind.MARKDOWN -> saveMd.launch(vm.suggestedName("md")); ExportKind.PNG -> savePng.launch(vm.suggestedName("png")) } },
            shareExport = { k -> scope.launch {
                val b = bytesFor(k) ?: return@launch
                val dir = File(ctx.cacheDir, "exports").also { it.mkdirs() }; dir.listFiles()?.forEach { it.delete() }
                val f = File(dir, vm.suggestedName(k.ext)); f.writeBytes(b)
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(k.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share ${k.label}")) } },
            openUrl = { u -> runCatching {
                val uri = Uri.parse(u)
                val intent = Intent(Intent.ACTION_VIEW).setData(if (uri.scheme == "file") FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(uri.path!!)) else uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(intent) }.onFailure { scope.launch { snack.showSnackbar("No app can open that link.") } } },
        )
    }

    // ---- back navigation: always peels off the top-most layer first
    BackHandler(enabled = vm.overlay != Overlay.None || vm.radial != null || vm.explore != null || vm.connectFrom != null || vm.multiSelect || vm.selection.isNotEmpty() || vm.selectedConnection != null || vm.addTypeOpen) {
        when {
            vm.radial != null -> vm.radial = null
            vm.overlay is Overlay.Trash -> vm.overlay = Overlay.Switcher
            vm.overlay != Overlay.None -> { vm.sealTyping(); vm.overlay = Overlay.None }
            vm.addTypeOpen -> vm.addTypeOpen = false
            vm.connectFrom != null -> vm.connectFrom = null
            vm.explore != null -> vm.stopExplore()
            vm.multiSelect -> vm.toggleMultiSelect()
            else -> vm.clearSelection()
        }
    }

    Box(Modifier.fillMaxSize()) {
        CanvasView(vm)
        if (!vm.loading) {
            TopBar(vm, {}, Modifier.align(Alignment.TopCenter))
            ModeBanner(vm, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 70.dp))
            if (s.showMinimap && vm.explore == null) Minimap(vm, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 70.dp, end = 10.dp))
            EmptyGuide(vm, Modifier.align(Alignment.Center))
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                if (vm.explore != null) GraphPanel(vm) else { ContextBar(vm, { id -> actions.pickImageFor(id) }); BottomControls(vm) }
            }
            vm.radial?.let { RadialMenu(vm, it, { id -> actions.pickImageFor(id) }) }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 150.dp), snackbar = { d -> Snackbar(d, containerColor = c.surfaceHigh, contentColor = c.text, actionColor = c.accent) })

        when (val o = vm.overlay) {
            Overlay.None -> {}
            Overlay.Switcher -> SwitcherSheet(vm, actions)
            Overlay.Trash -> TrashSheet(vm)
            Overlay.Search -> SearchOverlay(vm)
            Overlay.Templates -> TemplateGallery(vm)
            Overlay.Settings -> SettingsSheet(vm)
            Overlay.Export -> ExportSheet(vm, actions)
            Overlay.Help -> HelpOverlay({ vm.overlay = Overlay.None }, firstRun = false)
            Overlay.Graph -> {}
            Overlay.WorkspaceInfo -> WorkspaceInfoSheet(vm)
            is Overlay.NoteEditor -> NoteEditorSheet(vm, o.noteId, actions)
            is Overlay.ConnectionEditor -> ConnectionEditorSheet(vm, o.connectionId)
        }
        if (!vm.loading && !s.onboardingDone) HelpOverlay({ vm.updateSettings { it.copy(onboardingDone = true) } }, firstRun = true)
    }

    importReport?.let { r -> AlertDialog({ importReport = null }, containerColor = c.surface, title = { Text("Imported with fixes", color = c.text) },
        text = { Column { Text("“${r.doc.workspace.name}” was imported (${r.doc.notes.size} notes). Some problems in the file were repaired:", color = c.textMuted); for (w in r.warnings.distinct().take(8)) Text("• $w", color = c.text, style = MaterialTheme.typography.bodySmall) } },
        confirmButton = { TextButton({ importReport = null }) { Text("OK") } }) }
}
