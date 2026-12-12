package com.wealthvault.app.ui.money

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.ui.expenses.ExpensesScreen
import kotlinx.coroutines.flow.MutableStateFlow

/** What the Money tab should show when it next opens (from Home, More, a reminder…). */
object MoneyNav {
    enum class Target { TRANSACTIONS, BILLS, INSIGHTS, REVIEW }

    val request = MutableStateFlow<Target?>(null)
    fun open(t: Target) { request.value = t }

    /** A widget asked to open the Money tab (e.g. a bill tapped on the upcoming-payments widget). */
    val fromWidget = MutableStateFlow<Target?>(null)
    const val EXTRA_OPEN = "com.wealthvault.app.OPEN"
}

/** The Money tab: Transactions · Bills · Insights. Bills is the regular-expenses page shown inside it. */
@Composable
fun MoneyHost(onAddBill: (ExpenseCategory) -> Unit, onEditBill: (Long) -> Unit, onOpenInvest: () -> Unit = {}) {
    val vm: MoneyViewModel = hiltViewModel()
    var bills by rememberSaveable { mutableStateOf(false) }
    val req by MoneyNav.request.collectAsState()
    LaunchedEffect(req) {
        when (req ?: return@LaunchedEffect) {
            MoneyNav.Target.BILLS -> bills = true
            MoneyNav.Target.TRANSACTIONS -> { bills = false; vm.setTab(0) }
            MoneyNav.Target.INSIGHTS -> { bills = false; vm.setTab(1) }
            MoneyNav.Target.REVIEW -> { bills = false; vm.review() }
        }
        MoneyNav.request.value = null
    }
    if (bills) {
        ExpensesScreen(
            onBack = null, onAdd = onAddBill, onEdit = onEditBill,
            tabs = { MoneyTabs(1) { i -> if (i != 1) { bills = false; vm.setTab(if (i == 0) 0 else 1) } } },
        )
    } else {
        MoneyScreen(vm, onOpenBills = { bills = true }, topCard = { com.wealthvault.app.ui.invest.InvestSurplusCard(onOpenInvest) })
    }
}
