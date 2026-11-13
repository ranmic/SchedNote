package app.schednote

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** What the edit dialog is working on: a new reminder (taskId == null) or an existing one. */
data class Draft(
    val taskId: Long? = null,
    val pkg: String = "",
    val app: String = "",
    val title: String = "",
    val text: String = "",
    val due: Long? = null,
    /** Key of the original notification, if it's still in the drawer. */
    val nkey: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    quick: Boolean,
    sharedText: String?,
    onSharedConsumed: () -> Unit,
    onQuickSaved: () -> Unit,
) {
    val ctx = LocalContext.current
    val db = remember { Db.get(ctx) }
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var listenerOn by remember { mutableStateOf(CaptureService.isEnabled(ctx)) }
    var editing by remember { mutableStateOf<Draft?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        listenerOn = CaptureService.isEnabled(ctx)
        CaptureService.ensureBound(ctx)
        CaptureService.instance?.refresh()
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(sharedText) {
        if (sharedText != null) {
            editing = Draft(text = sharedText)
            onSharedConsumed()
        }
    }

    val active by CaptureService.active.collectAsState()
    val changes by Db.changes.collectAsState()
    var history by remember { mutableStateOf(emptyList<Captured>()) }
    var tasks by remember { mutableStateOf(emptyList<Task>()) }
    LaunchedEffect(changes) {
        val loaded = withContext(Dispatchers.IO) { db.history() to db.tasks() }
        history = loaded.first
        tasks = loaded.second
    }

    fun save(d: Draft, removeOriginal: Boolean) {
        val due = d.due ?: return
        scope.launch {
            withContext(Dispatchers.IO) {
                val id = d.taskId ?: db.addTask(d.pkg, d.app, d.title, d.text, due)
                if (d.taskId != null) db.updateTask(id, d.title, d.text, due)
                Reminders.cancel(ctx, id)
                Scheduler.schedule(ctx, id, due)
            }
            val key = d.nkey
            if (removeOriginal && key != null) CaptureService.instance?.dismiss(key)
            Toast.makeText(ctx, "Reminder set for ${Times.full(due)}", Toast.LENGTH_SHORT).show()
            editing = null
            if (quick) onQuickSaved()
        }
    }

    fun setDone(t: Task, done: Boolean) {
        scope.launch(Dispatchers.IO) {
            db.setDone(t.id, done)
            if (done) {
                Scheduler.cancel(ctx, t.id)
                Reminders.cancel(ctx, t.id)
            } else if (t.due > System.currentTimeMillis()) {
                Scheduler.schedule(ctx, t.id, t.due)
            }
        }
    }

    fun delete(t: Task) {
        scope.launch(Dispatchers.IO) {
            db.deleteTask(t.id)
            Scheduler.cancel(ctx, t.id)
            Reminders.cancel(ctx, t.id)
        }
    }

    val openCount = tasks.count { !it.done }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SchedNote") },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (Build.VERSION.SDK_INT >= 33) {
                                DropdownMenuItem(
                                    text = { Text("Add Quick Settings tile") },
                                    onClick = { menuOpen = false; requestTile(ctx) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Notification access") },
                                onClick = { menuOpen = false; openListenerSettings(ctx) },
                            )
                            DropdownMenuItem(
                                text = { Text("Clear notification history") },
                                onClick = {
                                    menuOpen = false
                                    scope.launch(Dispatchers.IO) { db.clearHistory() }
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Default.Notifications, contentDescription = null) },
                    label = { Text("Notifications") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = {
                        BadgedBox(badge = { if (openCount > 0) Badge { Text("$openCount") } }) {
                            Icon(Icons.Default.DateRange, contentDescription = null)
                        }
                    },
                    label = { Text("Reminders") },
                )
            }
        },
        floatingActionButton = {
            if (tab == 1) {
                FloatingActionButton(onClick = { editing = Draft() }) {
                    Icon(Icons.Default.Add, contentDescription = "New reminder")
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            if (tab == 0) {
                NotificationsTab(
                    listenerOn = listenerOn,
                    active = active,
                    history = history,
                    onPick = { c ->
                        val stillInDrawer = active.any { it.key == c.key }
                        editing = Draft(
                            pkg = c.pkg, app = c.app, title = c.title, text = c.text,
                            nkey = if (stillInDrawer) c.key else null,
                        )
                    },
                    onGrant = { openListenerSettings(ctx) },
                    onAppInfo = { openAppInfo(ctx) },
                )
            } else {
                TasksTab(
                    tasks = tasks,
                    onEdit = { t ->
                        editing = Draft(taskId = t.id, pkg = t.pkg, app = t.app, title = t.title, text = t.text, due = t.due)
                    },
                    onToggle = { t, done -> setDone(t, done) },
                    onDelete = { t -> delete(t) },
                )
            }
        }
    }

    editing?.let { d ->
        EditorDialog(
            draft = d,
            onDismiss = { editing = null },
            onSave = { draft, removeOriginal -> save(draft, removeOriginal) },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Notifications tab
// ---------------------------------------------------------------------------------------------

@Composable
private fun NotificationsTab(
    listenerOn: Boolean,
    active: List<Captured>,
    history: List<Captured>,
    onPick: (Captured) -> Unit,
    onGrant: () -> Unit,
    onAppInfo: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }

    fun matches(c: Captured): Boolean =
        query.isBlank() || listOf(c.app, c.title, c.text).any { it.contains(query, ignoreCase = true) }

    val inDrawer = remember(active) { active.map { Triple(it.pkg, it.title, it.text) }.toSet() }
    val shownActive = active.filter { matches(it) }
    val earlier = history.filter { Triple(it.pkg, it.title, it.text) !in inDrawer && matches(it) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search notifications") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, contentDescription = "Clear") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
            )
        }

        if (!listenerOn) {
            item { AccessCard(onGrant, onAppInfo) }
        }

        if (shownActive.isNotEmpty()) {
            item { SectionHeader("In your drawer now") }
            items(shownActive, key = { "a:" + it.key }) { c -> NotifRow(c) { onPick(c) } }
        }

        if (earlier.isNotEmpty()) {
            item { SectionHeader("Earlier") }
            items(earlier) { c -> NotifRow(c) { onPick(c) } }
        }

        if (listenerOn && shownActive.isEmpty() && earlier.isEmpty()) {
            item {
                if (query.isBlank()) {
                    EmptyState("Nothing yet", "New notifications will show up here. Tap one to turn it into a reminder.")
                } else {
                    EmptyState("No matches", "Try a different search.")
                }
            }
        }
    }
}

@Composable
private fun NotifRow(c: Captured, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { AppIcon(c.pkg) },
        overlineContent = { Text(c.app, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        headlineContent = {
            Text(
                c.title.ifBlank { c.app },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold,
            )
        },
        supportingContent = if (c.text.isNotBlank()) {
            { Text(c.text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        } else null,
        trailingContent = { Text(Times.ago(c.posted), style = MaterialTheme.typography.labelSmall) },
    )
}

@Composable
private fun AccessCard(onGrant: () -> Unit, onAppInfo: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Allow notification access", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "SchedNote needs to read your notifications so you can turn them into reminders. " +
                    "Everything stays on your phone.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "If the switch is greyed out: tap App info → ⋮ (top right) → Allow restricted settings, then try again.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onGrant) { Text("Grant access") }
                OutlinedButton(onClick = onAppInfo) { Text("App info") }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Reminders tab
// ---------------------------------------------------------------------------------------------

@Composable
private fun TasksTab(
    tasks: List<Task>,
    onEdit: (Task) -> Unit,
    onToggle: (Task, Boolean) -> Unit,
    onDelete: (Task) -> Unit,
) {
    val open = tasks.filter { !it.done }
    val done = tasks.filter { it.done }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (tasks.isEmpty()) {
            item {
                EmptyState(
                    "No reminders yet",
                    "Tap a notification to turn it into one, or use + to add your own.",
                )
            }
        }
        if (open.isNotEmpty()) {
            item { SectionHeader("Upcoming") }
            items(open, key = { it.id }) { t ->
                TaskRow(t, onClick = { onEdit(t) }, onToggle = { onToggle(t, it) }, onDelete = { onDelete(t) })
            }
        }
        if (done.isNotEmpty()) {
            item { SectionHeader("Done") }
            items(done, key = { it.id }) { t ->
                TaskRow(t, onClick = { onEdit(t) }, onToggle = { onToggle(t, it) }, onDelete = { onDelete(t) })
            }
        }
    }
}

@Composable
private fun TaskRow(t: Task, onClick: () -> Unit, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    val overdue = !t.done && t.due < System.currentTimeMillis()
    val whenText = Times.full(t.due) + (if (t.app.isNotBlank()) " · ${t.app}" else "")
    val headline = t.title.ifBlank { t.text.ifBlank { "Reminder" } }
    val details = if (t.title.isNotBlank()) t.text else ""

    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Checkbox(checked = t.done, onCheckedChange = onToggle) },
        overlineContent = {
            Text(
                whenText,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        headlineContent = {
            Text(
                headline,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
            )
        },
        supportingContent = if (details.isNotBlank()) {
            { Text(details, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        } else null,
        trailingContent = {
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete") }
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Edit dialog: title, details, and when
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditorDialog(
    draft: Draft,
    onDismiss: () -> Unit,
    onSave: (Draft, Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(draft.title) }
    var text by remember { mutableStateOf(draft.text) }
    var due by remember { mutableStateOf(draft.due) }
    var removeOriginal by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTimeFor by remember { mutableStateOf<LocalDate?>(null) }

    val options = remember {
        buildList {
            add("In 1 hour" to Times.inMinutes(60))
            add("In 3 hours" to Times.inMinutes(180))
            if (LocalTime.now().hour < 19) add("This evening" to Times.at(0, 20))
            add("Tomorrow 9:00" to Times.at(1, 9))
            add("Next week" to Times.at(7, 9))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.taskId == null) "Remind me" else "Edit reminder") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (draft.app.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(draft.pkg, sizeDp = 20)
                        Spacer(Modifier.size(8.dp))
                        Text(draft.app, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(12.dp))
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Details") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                Text("When", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, ms) in options) {
                        FilterChip(selected = due == ms, onClick = { due = ms }, label = { Text(label) })
                    }
                    AssistChip(
                        onClick = { pickDate = true },
                        label = { Text("Pick date & time") },
                        leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                val chosen = due
                Text(
                    if (chosen != null) "⏰  ${Times.full(chosen)}" else "Choose when to be reminded",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (chosen != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (draft.nkey != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { removeOriginal = !removeOriginal },
                    ) {
                        Checkbox(checked = removeOriginal, onCheckedChange = { removeOriginal = it })
                        Text("Clear it from the notification drawer", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = due != null && (title.isNotBlank() || text.isNotBlank()),
                onClick = { onSave(draft.copy(title = title.trim(), text = text.trim(), due = due), removeOriginal) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (pickDate) {
        val zone = ZoneId.systemDefault()
        val todayUtc = remember { LocalDate.now(zone).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
        val initial = (due?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: LocalDate.now(zone))
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = initial,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= todayUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let {
                        pickTimeFor = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    pickDate = false
                }) { Text("Next") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = dateState)
        }
    }

    pickTimeFor?.let { date ->
        val zone = ZoneId.systemDefault()
        val current = due?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val timeState = rememberTimePickerState(
            initialHour = current?.hour ?: 9,
            initialMinute = current?.minute ?: 0,
            is24Hour = DateFormat.is24HourFormat(ctx),
        )
        AlertDialog(
            onDismissRequest = { pickTimeFor = null },
            title = { Text("Time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    due = date.atTime(timeState.hour, timeState.minute).atZone(zone).toInstant().toEpochMilli()
                    pickTimeFor = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickTimeFor = null }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Small pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun AppIcon(pkg: String, sizeDp: Int = 40) {
    val ctx = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, pkg) {
        value = withContext(Dispatchers.IO) { IconCache.get(ctx, pkg) }
    }
    val b = bitmap
    if (b != null) {
        Image(bitmap = b, contentDescription = null, modifier = Modifier.size(sizeDp.dp))
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Notifications,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size((sizeDp * 0.6f).dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun EmptyState(title: String, body: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
