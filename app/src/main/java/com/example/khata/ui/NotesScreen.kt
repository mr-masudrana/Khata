package com.example.khata.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.khata.data.Note
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- রং ----------
// (হালকা থিম, গাঢ় থিম) — ০ নম্বর মানে ডিফল্ট (থিমের নিজস্ব রং)
private val noteColors = listOf(
    null,
    Color(0xFFFFF3B0) to Color(0xFF5C4B00),   // হলুদ
    Color(0xFFFFD9C7) to Color(0xFF5E2F1A),   // কমলা
    Color(0xFFFAD1D8) to Color(0xFF5B2230),   // গোলাপি
    Color(0xFFD7EBFF) to Color(0xFF163D5E),   // নীল
    Color(0xFFCFF2E0) to Color(0xFF164733),   // সবুজ
    Color(0xFFE6DAF7) to Color(0xFF3F2A63),   // বেগুনি
    Color(0xFFE5E1DA) to Color(0xFF3A3731)    // ধূসর
)

@Composable
private fun noteBg(index: Int): Color {
    val pair = noteColors.getOrNull(index)
    return when {
        pair == null -> MaterialTheme.colorScheme.surface
        isSystemInDarkTheme() -> pair.second
        else -> pair.first
    }
}

// ---------- চেকলিস্ট রূপান্তর ----------
private class CItem(val key: Long, text: String, checked: Boolean) {
    var text by mutableStateOf(text)
    var checked by mutableStateOf(checked)
}

private var itemKeySeq = 0L

private fun parseChecklist(body: String): List<Pair<String, Boolean>> =
    body.split('\n').filter { it.isNotEmpty() }.map {
        when {
            it.startsWith("[x] ") -> it.removePrefix("[x] ") to true
            it.startsWith("[ ] ") -> it.removePrefix("[ ] ") to false
            else -> it to false
        }
    }

private fun encodeChecklist(items: List<CItem>): String =
    items.filter { it.text.isNotBlank() }.joinToString("\n") { (if (it.checked) "[x] " else "[ ] ") + it.text.trim() }

private val dateFmt = SimpleDateFormat("d MMM, h:mm a", Locale("bn"))

// ================= নোটের তালিকা =================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NotesScreen(
    notes: List<Note>,
    onOpen: (Long) -> Unit,
    onNew: (checklist: Boolean) -> Unit,
    onBack: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(notes, query) {
        val q = query.trim()
        if (q.isEmpty()) notes
        else notes.filter { it.title.contains(q, true) || it.body.contains(q, true) }
    }
    val pinned = shown.filter { it.pinned }
    val others = shown.filter { !it.pinned }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("নোট") },
                navigationIcon = { BackButton(onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallFloatingActionButton(
                    onClick = { onNew(true) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                ) { Icon(Icons.Default.Check, "নতুন চেকলিস্ট") }
                ExtendedFloatingActionButton(
                    onClick = { onNew(false) },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("নতুন নোট") }
                )
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("নোটে খুঁজুন") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "মুছুন") }
                },
                singleLine = true, shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            )

            if (notes.isEmpty()) {
                EmptyState(Icons.Default.Lightbulb, "কোনো নোট নেই",
                    "আইডিয়া, মনে রাখার কথা বা কেনাকাটার তালিকা লিখে রাখুন")
            } else if (shown.isEmpty()) {
                EmptyState(Icons.Default.Search, "কিছু পাওয়া যায়নি", "অন্য শব্দ দিয়ে খুঁজে দেখুন")
            } else {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 160.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalItemSpacing = 10.dp
                ) {
                    if (pinned.isNotEmpty()) {
                        item(span = StaggeredGridItemSpan.FullLine) { GridLabel("পিন করা") }
                        gridItems(pinned, key = { it.id }) { NoteCard(it) { onOpen(it.id) } }
                        if (others.isNotEmpty()) item(span = StaggeredGridItemSpan.FullLine) { GridLabel("অন্যান্য") }
                    }
                    gridItems(others, key = { it.id }) { NoteCard(it) { onOpen(it.id) } }
                }
            }
        }
    }
}

@Composable
private fun GridLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 6.dp))
}

@Composable
private fun NoteCard(n: Note, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(noteBg(n.color))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        if (n.title.isNotBlank()) {
            Row(verticalAlignment = Alignment.Top) {
                Text(n.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (n.pinned) Icon(Icons.Filled.PushPin, null, Modifier.size(16.dp).padding(start = 2.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
        } else if (n.pinned) {
            Icon(Icons.Filled.PushPin, null, Modifier.size(16.dp).align(Alignment.End),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (n.isChecklist) {
            val items = parseChecklist(n.body)
            items.take(6).forEach { (t, done) ->
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 1.dp)) {
                    Text(if (done) "☑" else "☐", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(6.dp))
                    Text(t, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                        color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                }
            }
            if (items.size > 6) {
                Text("আরও ${(items.size - 6).toLong().bn()} টি", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        } else if (n.body.isNotBlank()) {
            Text(n.body, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ================= নোট লেখা/সম্পাদনা =================
/**
 * note == null হলে নতুন নোট (newChecklist অনুযায়ী ধরন)। ব্যাক চাপলে বা অ্যাপ থেমে গেলে নিজে সেভ হয়;
 * পুরো ফাঁকা নোট সেভ হয় না (আগের নোট ফাঁকা করলে মুছে যায়)।
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    note: Note?,
    newChecklist: Boolean,
    onSave: (Note) -> Unit,
    onDelete: (Long) -> Unit,
    onBack: () -> Unit
) {
    // নতুন নোটের id এখনই ঠিক করে নিই — তাই বারবার সেভ হলেও একটাই নোট থাকে
    val noteId = remember { note?.id ?: System.currentTimeMillis() }
    val createdAt = remember { note?.createdAt ?: System.currentTimeMillis() }
    var isChecklist by remember { mutableStateOf(note?.isChecklist ?: newChecklist) }
    var title by remember { mutableStateOf(note?.title ?: "") }
    var body by remember { mutableStateOf(if (note?.isChecklist == false || (note == null && !newChecklist)) note?.body ?: "" else "") }
    val citems = remember {
        mutableStateListOf<CItem>().also { l ->
            if (note?.isChecklist == true) parseChecklist(note.body).forEach { l.add(CItem(itemKeySeq++, it.first, it.second)) }
            if (l.isEmpty() && (note?.isChecklist ?: newChecklist)) l.add(CItem(itemKeySeq++, "", false))
        }
    }
    var color by remember { mutableIntStateOf(note?.color ?: 0) }
    var pinned by remember { mutableStateOf(note?.pinned ?: false) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var focusKey by remember { mutableLongStateOf(-1L) }
    var finished by remember { mutableStateOf(false) }   // মোছা/বের হওয়ার পর আর সেভ নয়

    fun currentBody() = if (isChecklist) encodeChecklist(citems) else body.trim()

    fun save() {
        if (finished) return
        val b = currentBody()
        val t = title.trim()
        if (t.isEmpty() && b.isEmpty()) {
            if (note != null) onDelete(noteId)
            return
        }
        val changed = note == null || note.title != t || note.body != b || note.isChecklist != isChecklist ||
            note.color != color || note.pinned != pinned
        if (changed) {
            onSave(Note(noteId, t, b, isChecklist, color, pinned, createdAt, System.currentTimeMillis()))
        }
    }

    fun leave() { save(); finished = true; onBack() }

    BackHandler { leave() }

    // অ্যাপ ব্যাকগ্রাউন্ডে গেলেও লেখা যেন হারায় না
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestSave by rememberUpdatedState { save() }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) latestSave() }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val bg = noteBg(color)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)

    Scaffold(
        containerColor = bg,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { BackButton { leave() } },
                actions = {
                    IconButton(onClick = { pinned = !pinned }) {
                        Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            if (pinned) "পিন খুলুন" else "পিন করুন")
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "আরও অপশন") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (isChecklist) "সাধারণ লেখায় বদলান" else "চেকলিস্টে বদলান") },
                                onClick = {
                                    menuOpen = false
                                    if (isChecklist) {
                                        body = citems.filter { it.text.isNotBlank() }.joinToString("\n") { it.text.trim() }
                                        isChecklist = false
                                    } else {
                                        citems.clear()
                                        body.split('\n').filter { it.isNotBlank() }
                                            .forEach { citems.add(CItem(itemKeySeq++, it.trim(), false)) }
                                        if (citems.isEmpty()) citems.add(CItem(itemKeySeq++, "", false))
                                        isChecklist = true
                                    }
                                }
                            )
                            if (note != null) {
                                DropdownMenuItem(
                                    text = { Text("নোট মুছুন", color = Red) },
                                    onClick = { menuOpen = false; confirmDelete = true }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bg)
            )
        },
        bottomBar = {
            Column(Modifier.background(bg).navigationBarsPadding().imePadding()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(noteColors.indices.toList()) { i ->
                        val selected = i == color
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(noteBg(i))
                                .border(if (selected) 2.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    CircleShape)
                                .clickable { color = i },
                            contentAlignment = Alignment.Center
                        ) { if (selected) Icon(Icons.Default.Check, "নির্বাচিত", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) }
                    }
                }
                note?.let {
                    Text("সম্পাদনা: ${dateFmt.format(Date(it.updatedAt))}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                }
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            BasicTextField(
                value = title, onValueChange = { title = it },
                textStyle = MaterialTheme.typography.titleLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box { if (title.isEmpty()) Text("শিরোনাম", style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant); inner() }
                }
            )
            Spacer(Modifier.height(12.dp))

            if (!isChecklist) {
                BasicTextField(
                    value = body, onValueChange = { body = it },
                    textStyle = textStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
                    decorationBox = { inner ->
                        Box { if (body.isEmpty()) Text("নোট লিখুন", style = textStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant); inner() }
                    }
                )
            } else {
                citems.forEachIndexed { idx, item ->
                    key(item.key) {
                        val fr = remember { FocusRequester() }
                        LaunchedEffect(focusKey) { if (focusKey == item.key) { fr.requestFocus(); focusKey = -1L } }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = item.checked, onCheckedChange = { item.checked = it })
                            BasicTextField(
                                value = item.text, onValueChange = { item.text = it },
                                textStyle = textStyle.copy(
                                    textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                                    color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant
                                            else MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = {
                                    val n = CItem(itemKeySeq++, "", false)
                                    citems.add(idx + 1, n); focusKey = n.key
                                }),
                                modifier = Modifier.weight(1f).focusRequester(fr).padding(vertical = 8.dp)
                            )
                            IconButton(onClick = { citems.remove(item); if (citems.isEmpty()) citems.add(CItem(itemKeySeq++, "", false)) }) {
                                Icon(Icons.Default.Close, "আইটেম সরান", Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                TextButton(onClick = {
                    val n = CItem(itemKeySeq++, "", false); citems.add(n); focusKey = n.key
                }) { BtnIcon(Icons.Default.Add); Text("আইটেম যোগ করুন") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("নোট মুছবেন?") },
            text = { Text("মুছে ফেললে নোটটি আর ফেরানো যাবে না।") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false; finished = true
                    onDelete(noteId); onBack()
                }) { Text("মুছুন", color = Red) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("বাতিল") } }
        )
    }
}
