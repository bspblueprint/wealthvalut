package com.wealthvault.app.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.DynamicForm
import com.wealthvault.app.ui.components.ScreenScaffold

@Composable
fun EditorScreen(onDone: () -> Unit, vm: EditorViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var searchOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(ui.done) { if (ui.done) onDone() }
    val searchTrailing: @Composable () -> Unit = {
        IconButton(onClick = { searchOpen = true }) { Icon(Icons.Filled.Search, "Search AMFI") }
    }

    ScreenScaffold(
        topBar = {
            AppTopBar(ui.title, onBack = onDone) {
                if (!ui.isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                IconButton(onClick = vm::save, enabled = !ui.saving) { Icon(Icons.Filled.Check, "Save") }
            }
        },
    ) { padding ->
        if (ui.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@ScreenScaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (ui.supportsAmfiSearch) {
                Button(onClick = { searchOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Search, null, Modifier.size(18.dp)); Text("  Search fund on AMFI")
                }
            }
            DynamicForm(
                specs = ui.specs,
                values = ui.values,
                errors = ui.errors,
                onChange = vm::onChange,
                trailingFor = { key -> if (ui.supportsAmfiSearch && key == X.SCHEME_CODE) searchTrailing else null },
            )
            if (ui.errors.isNotEmpty()) {
                Text("Please fix the highlighted fields", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = vm::save, enabled = !ui.saving, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(if (ui.isNew) "Save" else "Save changes")
            }
        }
    }

    if (searchOpen) {
        AlertDialog(
            onDismissRequest = { searchOpen = false },
            title = { Text("Find your fund") },
            text = {
                Column {
                    OutlinedTextField(
                        value = ui.schemeQuery, onValueChange = vm::searchSchemes, singleLine = true,
                        placeholder = { Text("e.g. parag parikh flexi direct") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth(),
                    )
                    when {
                        ui.schemeSearching -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        ui.schemeError != null -> Text(ui.schemeError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                        else -> LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                            items(ui.schemeResults, key = { it.code }) { s ->
                                Column(Modifier.fillMaxWidth().clickable { vm.pickScheme(s); searchOpen = false }.padding(vertical = 10.dp)) {
                                    Text(s.name, style = MaterialTheme.typography.bodyMedium)
                                    Text("Code ${s.code} · NAV ₹${s.nav} · ${s.date}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { searchOpen = false }) { Text("Close") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this entry?") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
