package com.example.khata.ui

import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.SwapVert
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.example.khata.data.AppDatabase
import com.example.khata.data.AppNotifications
import com.example.khata.data.AutoBackup
import com.example.khata.data.BackupManager
import com.example.khata.data.PinStore
import com.example.khata.data.TxType

private class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "হোম", Icons.Default.Home),
    Tab("txns", "লেনদেন", Icons.Default.SwapVert),
    Tab("parties", "কাস্টমার", Icons.Default.Groups),
    Tab("more", "আরও", Icons.Default.MoreHoriz)
)

@Composable
fun AppNav(nav: NavHostController, uid: String) {
    // ডাটাবেস (Keystore, মাইগ্রেশনসহ) আগে ব্যাকগ্রাউন্ডে খুলি — মেইন থ্রেড আটকে ANR যেন না হয়
    val appCtx = LocalContext.current
    var dbReady by remember(uid) { mutableStateOf(false) }
    var dbError by remember(uid) { mutableStateOf<String?>(null) }
    LaunchedEffect(uid) {
        try {
            withContext(Dispatchers.IO) { AppDatabase.forUser(appCtx, uid) }
            dbReady = true
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { dbError = e.message ?: "ডাটাবেস খোলা যায়নি" }
    }
    if (!dbReady) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val err = dbError
            if (err != null) Text(err, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
            else CircularProgressIndicator()
        }
        return
    }

    // অ্যাকাউন্ট (ও ডাটাবেস-জেনারেশন) অনুযায়ী আলাদা ViewModel — এক অ্যাকাউন্টের ডাটা অন্যটিতে দেখায় না
    val vm: LedgerViewModel = viewModel(key = "${uid}_${AppDatabase.generation}")
    RestorePrompt(uid)
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBar = tabs.any { it.route == route }

    val customers by vm.customers.collectAsStateWithLifecycle()
    val suppliers by vm.suppliers.collectAsStateWithLifecycle()
    val cash by vm.todayCashState.collectAsStateWithLifecycle()
    val recent by vm.recentTxns.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    // অটো ব্যাকআপ/অ্যাপ আপডেটের খবর (এই অ্যাকাউন্টের + সবার জন্য)
    val allNotifs by AppNotifications.flow(appCtx).collectAsStateWithLifecycle()
    val notifs = remember(allNotifs, uid) { allNotifs.filter { it.uid == null || it.uid == uid } }
    val unreadNotifs = notifs.count { !it.read }
    val notes by vm.notes.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // উপরের স্ট্যাটাস-বার জায়গা প্রতিটি পাতা নিজে সামলায়
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        bottomBar = {
            if (showBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = {
                                nav.navigate(t.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {

            composable("home") {
                HomeScreen(customers, suppliers, cash, recent,
                    onOpenParty = { nav.navigate("party/$it") },
                    onAddParty = { nav.navigate("add/$it") },
                    onAddCash = { s, a, n -> vm.addCash(s, a, n) },
                    onSeeTxns = { switchTab(nav, "txns") },
                    onSeeParties = { switchTab(nav, "parties") },
                    onOpenProfile = { nav.navigate("profile") },
                    alertCount = alerts.size + unreadNotifs,
                    onOpenAlerts = { nav.navigate("alerts") })
            }

            composable("alerts") {
                AlertsScreen(alerts, notifs,
                    onOpenParty = { nav.navigate("party/$it") },
                    onOpenBackup = { nav.navigate("backup") },
                    onClearNotifs = { AppNotifications.clearFor(appCtx, uid) },
                    onBack = { nav.popBackStack() })
            }

            composable("txns") {
                // সীমাহীন তালিকা শুধু এই ট্যাব খোলা থাকলেই লোড হয়
                val allTxns by vm.allTxnsState.collectAsStateWithLifecycle()
                val allCash by vm.allCashState.collectAsStateWithLifecycle()
                TransactionsScreen(allTxns, allCash,
                    onOpenParty = { nav.navigate("party/$it") },
                    onAddCash = { s, a, n -> vm.addCash(s, a, n) })
            }

            composable("parties") {
                PartiesScreen(customers, suppliers,
                    onOpen = { nav.navigate("party/$it") },
                    onAdd = { nav.navigate("add/$it") })
            }

            composable("more") {
                MoreScreen(
                    noteCount = notes.size,
                    onNotes = { nav.navigate("notes") },
                    onProfile = { nav.navigate("profile") },
                    onAbout = { nav.navigate("about") },
                    onBackup = { nav.navigate("backup") },
                    onSecurity = { nav.navigate("security") },
                    onData = { nav.navigate("data") },
                    onHistory = { nav.navigate("history") })
            }
            composable("notes") {
                NotesScreen(notes,
                    onOpen = { nav.navigate("note/$it/false") },
                    onNew = { checklist -> nav.navigate("note/-1/$checklist") },
                    onBack = { nav.popBackStack() })
            }
            composable("note/{id}/{checklist}",
                listOf(navArgument("id") { type = NavType.LongType }, navArgument("checklist") { type = NavType.BoolType })) {
                val id = it.arguments!!.getLong("id")
                val checklist = it.arguments?.getBoolean("checklist") ?: false
                // নতুন নোটে id = -1; পুরনো নোট ডাটাবেস থেকে এনে তারপর এডিটর খুলি
                var loaded by remember(id) { mutableStateOf(id < 0) }
                var existing by remember(id) { mutableStateOf<com.example.khata.data.Note?>(null) }
                LaunchedEffect(id) {
                    if (id >= 0) { existing = vm.noteById(id); loaded = true }
                }
                if (loaded) {
                    NoteEditorScreen(existing, checklist,
                        onSave = { n -> vm.saveNote(n) },
                        onDelete = { nid -> vm.deleteNote(nid) },
                        onBack = { nav.popBackStack() })
                }
            }
            composable("about") { AboutScreen(onBack = { nav.popBackStack() }) }
            composable("data") { DataScreen(customers, suppliers, onBack = { nav.popBackStack() }) }
            composable("history") { HistoryScreen(onBack = { nav.popBackStack() }, onOpenParty = { nav.navigate("party/$it") }) }

            composable("add/{supplier}", listOf(navArgument("supplier") { type = NavType.BoolType })) {
                val supplier = it.arguments?.getBoolean("supplier") ?: false
                AddPartyScreen(supplier,
                    onSave = { n, p, photo -> vm.addParty(n, p, supplier, photo); nav.popBackStack() },
                    onBack = { nav.popBackStack() })
            }

            composable("party/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                val id = it.arguments!!.getLong("id")
                val partyFlow = remember(id) { vm.party(id) }
                val txnFlow = remember(id) { vm.txns(id) }
                val party by partyFlow.collectAsStateWithLifecycle(null)
                val txns by txnFlow.collectAsStateWithLifecycle(emptyList())
                PartyDetailScreen(party, txns,
                    onAdd = { type: TxType, amt: Long, note: String?, date: Long -> vm.addTxn(id, type, amt, note, date) },
                    onUpdate = { t -> vm.updateTxn(t) },
                    onDelete = { t -> vm.deleteTxn(t) },
                    onEditParty = { n, ph -> vm.updateParty(id, n, ph) },
                    onDeleteParty = { vm.deleteParty(id); nav.popBackStack() },
                    onPhoto = { url -> vm.updatePartyPhoto(id, url) },
                    onPromise = { ts -> vm.setPromise(id, ts) },
                    onBack = { nav.popBackStack() })
            }

            composable("profile") {
                ProfileScreen(onBack = { nav.popBackStack() })
            }

            composable("backup") {
                BackupScreen(onBack = { nav.popBackStack() })
            }

            composable("security") {
                val act = LocalContext.current as FragmentActivity
                SecurityScreen(remember { PinStore(act) }, act, onBack = { nav.popBackStack() })
            }
        }
    }
}

private fun switchTab(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * নতুন ফোনে/নতুন লগইনে: এই অ্যাকাউন্টের লোকাল হিসাব ফাঁকা কিন্তু ক্লাউডে ব্যাকআপ আছে — একবার জিজ্ঞেস করে।
 * (আগের পাসফ্রেজ-এনক্রিপ্টেড পুরনো ব্যাকআপ আর ফেরানো যায় না, তাই সেটার জন্য প্রম্পট আসে না।)
 */
@Composable
private fun RestorePrompt(uid: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var offer by remember(uid) { mutableStateOf<Long?>(null) }
    var busy by remember(uid) { mutableStateOf(false) }

    fun markDone() {
        ctx.getSharedPreferences("restore_prompt", Context.MODE_PRIVATE).edit().putBoolean(uid, true).apply()
    }

    LaunchedEffect(uid) {
        val prefs = ctx.getSharedPreferences("restore_prompt", Context.MODE_PRIVATE)
        if (prefs.getBoolean(uid, false)) return@LaunchedEffect
        val empty = withContext(Dispatchers.IO) {
            val dao = AppDatabase.forUser(ctx, uid).dao()
            dao.allParties().isEmpty() && dao.allCash().isEmpty()
        }
        if (!empty) { markDone(); return@LaunchedEffect }
        val head = BackupManager.headOrNull()
        if (head?.updatedAt != null && !head.legacyEncrypted) offer = head.updatedAt
    }

    offer?.let { at ->
        AlertDialog(
            onDismissRequest = { if (!busy) { markDone(); offer = null } },
            title = { Text("ক্লাউড ব্যাকআপ পাওয়া গেছে") },
            text = {
                Text("এই অ্যাকাউন্টে আপনার আগের হিসাবের ব্যাকআপ আছে (সর্বশেষ: " +
                    SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale("bn")).format(Date(at)) +
                    ")। এখন ফিরিয়ে আনবেন?")
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        try {
                            BackupManager.download(AppDatabase.forUser(ctx, uid))
                            AutoBackup.markBaseline(ctx, uid)
                            Toast.makeText(ctx, "হিসাব ফিরে এসেছে", Toast.LENGTH_SHORT).show()
                            markDone(); offer = null
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            Toast.makeText(ctx, "ব্যর্থ: ${e.message}", Toast.LENGTH_LONG).show()
                        } finally { busy = false }
                    }
                }) { Text(if (busy) "চলছে…" else "ফিরিয়ে আনুন") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { markDone(); offer = null }) { Text("পরে") }
            }
        )
    }
}
