package dev.rez.screenshift

import android.app.Application
import android.content.Intent
import androidx.core.net.toUri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache

class ScreenshiftApp : Application(), SingletonImageLoader.Factory {
    val store by lazy { OrganizationStore(this) }
    override fun newImageLoader(context: android.content.Context) = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizeBytes(64L * 1024 * 1024).build() }
        .diskCache(null)
        .build()
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<GalleryViewModel>()

    override fun onResume() {
        super.onResume()
        model.resume()
    }

    override fun onPause() {
        model.pause()
        super.onPause()
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            val s by model.state.collectAsStateWithLifecycle()
            ScreenshiftTheme(hue = s.org.hue, black = s.org.black) {
                val access = rememberLauncherForActivityResult(RequestMultiplePermissions()) { model.resume() }
                val write = rememberLauncherForActivityResult(StartIntentSenderForResult()) {
                    model.onAuthorization(it.resultCode == RESULT_OK)
                }
                val trash = rememberLauncherForActivityResult(StartIntentSenderForResult()) {
                    model.trashResult(it.resultCode == RESULT_OK)
                }
                val backup = rememberLauncherForActivityResult(CreateDocument("application/json")) {
                    it?.let(model::export)
                }
                val restore = rememberLauncherForActivityResult(OpenDocument()) {
                    it?.let(model::importBackup)
                }
                LaunchedEffect(model) {
                    for (action in model.requests) {
                        if (action == "backup") backup.launch("Screenshift-${java.time.LocalDate.now()}.json")
                        else restore.launch(arrayOf("application/json", "text/plain"))
                    }
                }
                var requested by rememberSaveable { mutableStateOf(false) }
                val ask = { requested = true; access.launch(readPermissions()) }
                val settings = {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
                }
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                        when {
                            s.access == Access.Denied && !s.loading -> Welcome(s.hasSavedRoot, requested, ask, settings)
                            s.root != null -> key(s.root) {
                                Box(Modifier.fillMaxSize().coveredByOverlay(s.picking)) {
                                    Home(s, model, ask, settings)
                                }
                                if (s.picking) MotionLayer({ model.refresh(false) }) { dismiss ->
                                    FolderPicker(s, model, ask, settings, dismiss)
                                }
                            }
                            s.picking -> FolderPicker(s, model, ask, settings)
                            else -> LoadingIndicator(Modifier.align(Alignment.Center))
                        }
                        if (s.loading && s.root != null) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                if (s.editing.isNotEmpty()) TagEditor(s, model, s.editing)
                s.restoring?.let { RestorePanel(it, model) }
                if (s.trashBatch.isNotEmpty() && !s.busy) {
                    ConfirmTrash(s.trashBatch, { model.trashResult(false) }) {
                        model.trash { trash.launch(IntentSenderRequest.Builder(it).build()) }
                    }
                }
                if (s.destinationOpen && s.root != null) DestinationPicker(s, model)
                if (s.plan != null && !s.awaiting) ConfirmMove(s.plan!!, { model.destinations(true) }) {
                    model.authorize { write.launch(IntentSenderRequest.Builder(it).build()) }
                }
                s.activity?.let { BusyPanel(it, s.progress) }
                if (!s.busy) s.trashOutcome?.let { TrashResultDialog(it, model::dismissTrashOutcome) }
                val root = s.root
                if (!s.busy && s.message == null && root != null) s.moveOutcome?.let { outcome ->
                    MoveResultDialog(outcome, root, model::dismissMoveOutcome) { path ->
                        model.dismissMoveOutcome()
                        model.browse(path)
                    }
                }
                s.message?.let { message ->
                    AlertDialog(onDismissRequest = model::dismissMessage, text = { Text(message) },
                        confirmButton = { TextButton(onClick = model::dismissMessage) { Text("OK") } })
                }
            }
        }
    }
}

@Composable
fun Welcome(returning: Boolean, requested: Boolean, ask: () -> Unit, settings: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 26.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        PhotoPrints()
        Spacer(Modifier.height(22.dp))
        Text(
            if (returning) "Photo access is off" else "Screenshift",
            fontSize = if (returning) 32.sp else 42.sp,
            lineHeight = if (returning) 38.sp else 48.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = if (returning) (-1).sp else (-2).sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        if (!returning) {
            Text("Offline screenshot organizer.", style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
        }
        Text(
            if (returning) {
                "Allow photo access so Screenshift can read your screenshot folder again. Your folders, tags, and notes are still saved."
            } else {
                "Allow access to all photos to browse, sort, and move screenshots between folders. With selected photos, you can browse only."
            },
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 390.dp), color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(32.dp))
        ActionButton(ask, Modifier.widthIn(max = 390.dp).fillMaxWidth().heightIn(min = 62.dp)) {
            Text("Allow photo access", style = MaterialTheme.typography.titleMedium)
        }
        if (returning || requested) {
            Spacer(Modifier.height(6.dp))
            TextButton(settings) { Text("Open app settings") }
        }
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Offline only. No account, no tracking. You confirm every move.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun LimitedAccess(ask: () -> Unit, settings: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(20.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp)) {
            Text("Selected photos only. Allow all photos to move files.", style = MaterialTheme.typography.bodyMedium)
            Row {
                TextButton(ask) { Text("Change access") }
                TextButton(settings) { Text("Settings") }
            }
        }
    }
}
