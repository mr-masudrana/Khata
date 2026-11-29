package com.example.khata.ui

import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import com.example.khata.data.PinStore
import com.example.khata.data.TxType

@Composable
fun AppNav(nav: androidx.navigation.NavHostController, vm: LedgerViewModel = viewModel()) {
    NavHost(nav, startDestination = "customers") {

        composable("customers") {
            val list by vm.customers.collectAsStateWithLifecycle()
            PartyListScreen("আমার খাতা", "সরবরাহকারী", list,
                onOpen = { nav.navigate("party/$it") },
                onAdd = { nav.navigate("add/false") },
                onSwitch = { nav.navigate("suppliers") },
                onCash = { nav.navigate("cash") },
                onBackup = { nav.navigate("backup") },
                onSecurity = { nav.navigate("security") })
        }

        composable("suppliers") {
            val list by vm.suppliers.collectAsStateWithLifecycle()
            PartyListScreen("সরবরাহকারী", "কাস্টমার", list,
                onOpen = { nav.navigate("party/$it") },
                onAdd = { nav.navigate("add/true") },
                onSwitch = { nav.popBackStack() },
                onCash = { nav.navigate("cash") },
                onBackup = { nav.navigate("backup") },
                onSecurity = { nav.navigate("security") })
        }

        composable("add/{supplier}", listOf(navArgument("supplier") { type = NavType.BoolType })) {
            val supplier = it.arguments?.getBoolean("supplier") ?: false
            AddPartyScreen(supplier,
                onSave = { n, p -> vm.addParty(n, p, supplier); nav.popBackStack() },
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
                onBack = { nav.popBackStack() })
        }

        composable("backup") {
            val c by vm.customers.collectAsStateWithLifecycle()
            val sp by vm.suppliers.collectAsStateWithLifecycle()
            BackupScreen(c, sp, onBack = { nav.popBackStack() })
        }

        composable("security") {
            val act = LocalContext.current as FragmentActivity
            SecurityScreen(remember { PinStore(act) }, act, onBack = { nav.popBackStack() })
        }

        composable("cash") {
            val cashFlow = remember { vm.todayCash() }
            val entries by cashFlow.collectAsStateWithLifecycle(emptyList())
            CashBoxScreen(entries, onAdd = { s, a, n -> vm.addCash(s, a, n) }, onBack = { nav.popBackStack() })
        }
    }
}
