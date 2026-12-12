package com.wealthvault.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.domain.model.FieldKind
import com.wealthvault.app.domain.model.FieldSpec
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Renders any list of [FieldSpec]s, grouped into cards by section. [trailingFor] lets a screen
 * attach an action to a specific field (e.g. "search AMFI" next to the scheme code).
 */
@Composable
fun DynamicForm(
    specs: List<FieldSpec>,
    values: Map<String, String>,
    errors: Map<String, String>,
    onChange: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    trailingFor: (String) -> (@Composable () -> Unit)? = { null },
) {
    val sections = specs.groupBy { it.section }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        sections.forEach { (section, fields) ->
            SectionCard(title = section) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    fields.forEach { spec ->
                        FormField(spec, values[spec.key].orEmpty(), errors[spec.key], { onChange(spec.key, it) }, trailingFor(spec.key))
                    }
                }
            }
        }
    }
}

@Composable
private fun FormField(spec: FieldSpec, value: String, error: String?, onChange: (String) -> Unit, trailing: (@Composable () -> Unit)?) {
    val label = if (spec.required) "${spec.label} *" else spec.label
    when (spec.kind) {
        FieldKind.CHOICE -> ChoiceField(label, value, spec.options, onChange)
        FieldKind.DATE -> DateField(label, value, error, spec.helper, onChange)
        else -> {
            val keyboard = when (spec.kind) {
                FieldKind.INTEGER -> KeyboardType.Number
                FieldKind.DECIMAL, FieldKind.MONEY, FieldKind.PERCENT -> KeyboardType.Decimal
                else -> KeyboardType.Text
            }
            val message = error ?: spec.helper
            val supporting: (@Composable () -> Unit)? = if (message != null) { { Text(message) } } else null
            val prefix: (@Composable () -> Unit)? = if (spec.kind == FieldKind.MONEY) { { Text("₹ ") } } else null
            val suffix: (@Composable () -> Unit)? = if (spec.kind == FieldKind.PERCENT) { { Text("%") } } else null
            OutlinedTextField(
                value = value,
                onValueChange = { v ->
                    val clean = if (keyboard == KeyboardType.Text) v else v.filter { it.isDigit() || it == '.' }
                    onChange(clean)
                },
                label = { Text(label) },
                prefix = prefix,
                suffix = suffix,
                supportingText = supporting,
                isError = error != null,
                singleLine = true,
                trailingIcon = trailing,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboard,
                    capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun ChoiceField(label: String, value: String, options: List<String>, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        // Transparent overlay so the whole field opens the menu.
        Box(Modifier.matchParentSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(opt) }, onClick = { onChange(opt); open = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, error: String?, helper: String?, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val date = remember(value) { runCatching { LocalDate.parse(value) }.getOrNull() }
    val message = error ?: helper
    val supporting: (@Composable () -> Unit)? = if (message != null) { { Text(message) } } else null
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = date?.let { Dates.short(it) } ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            isError = error != null,
            supportingText = supporting,
            trailingIcon = {
                if (date != null) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, "Clear date") }
                else IconButton(onClick = { open = true }) { Icon(Icons.Filled.Event, "Pick date") }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            Modifier.matchParentSize().padding(end = 56.dp).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = true },
        )
    }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: LocalDate.now()).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms -> onChange(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state = state, title = { Text(label, Modifier.padding(start = 24.dp, top = 16.dp), style = MaterialTheme.typography.labelLarge) }) }
    }
}
