package app.notesphere

import android.app.Application
import app.notesphere.core.model.Clock
import app.notesphere.core.persist.WorkspaceStore
import app.notesphere.data.SettingsRepository
import app.notesphere.ui.canvas.ImageStore
import java.io.File

class Container(val app: Application) {
    val store = WorkspaceStore(File(app.filesDir, "data"), Clock.System)
    val settings = SettingsRepository(app)
    val images = ImageStore(app)
    val attachments = File(app.filesDir, "attachments").also { it.mkdirs() }
}

class NoteSphereApp : Application() {
    lateinit var container: Container
    override fun onCreate() {
        super.onCreate()
        container = Container(this)
        runCatching { container.store.purgeTrash() }          // permanently remove items deleted > 30 days ago
    }
}
