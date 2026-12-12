package com.wealthvault.app.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.data.market.AmfiNavService
import com.wealthvault.app.data.market.AmfiScheme
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.FieldSpec
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.model.InsuranceType
import com.wealthvault.app.domain.model.K
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.X
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

enum class EditorKind { ASSET, LIABILITY, INSURANCE, GOAL, EXPENSE }

data class EditorUi(
    val title: String = "",
    val specs: List<FieldSpec> = emptyList(),
    val values: Map<String, String> = emptyMap(),
    val errors: Map<String, String> = emptyMap(),
    val isNew: Boolean = true,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val done: Boolean = false,
    val supportsAmfiSearch: Boolean = false,
    val schemeQuery: String = "",
    val schemeResults: List<AmfiScheme> = emptyList(),
    val schemeSearching: Boolean = false,
    val schemeError: String? = null,
)

/**
 * One editor for every entity: assets of all 19 types, liabilities, policies and goals.
 * Field lists come from the domain specs, so the screen never needs per-type code.
 */
@HiltViewModel
class EditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: FinanceRepository,
    private val amfi: AmfiNavService,
) : ViewModel() {

    private val kind = EditorKind.valueOf(savedState.get<String>("kind") ?: EditorKind.ASSET.name)
    private val typeName = savedState.get<String>("type") ?: ""
    private val id = savedState.get<Long>("id") ?: 0L

    private val _ui = MutableStateFlow(EditorUi())
    val ui: StateFlow<EditorUi> = _ui.asStateFlow()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val (title, specs, values) = when (kind) {
                EditorKind.ASSET -> {
                    val t = AssetType.valueOf(typeName)
                    val existing = if (id > 0) repo.asset(id) else null
                    Triple(t.label, t.fields, existing?.let(FormCodec::assetToForm) ?: FormCodec.defaults(t.fields))
                }
                EditorKind.LIABILITY -> {
                    val t = LiabilityType.valueOf(typeName)
                    val specs = FormCodec.liabilitySpecs(t)
                    val existing = if (id > 0) repo.liability(id) else null
                    Triple(t.label, specs, existing?.let(FormCodec::liabilityToForm) ?: FormCodec.defaults(specs))
                }
                EditorKind.INSURANCE -> {
                    val t = InsuranceType.valueOf(typeName)
                    val specs = FormCodec.insuranceSpecs(t)
                    val existing = if (id > 0) repo.policy(id) else null
                    Triple("${t.label} insurance", specs, existing?.let(FormCodec::insuranceToForm) ?: FormCodec.defaults(specs))
                }
                EditorKind.GOAL -> {
                    val existing = if (id > 0) repo.goal(id) else null
                    Triple("Goal", FormCodec.goalSpecs, existing?.let(FormCodec::goalToForm) ?: FormCodec.defaults(FormCodec.goalSpecs))
                }
                EditorKind.EXPENSE -> {
                    val existing = if (id > 0) repo.expense(id) else null
                    val category = runCatching { ExpenseCategory.valueOf(typeName) }.getOrDefault(ExpenseCategory.OTHER)
                    Triple(
                        if (existing != null) "expense" else if (category == ExpenseCategory.OTHER) "expense" else category.label,
                        FormCodec.expenseSpecs(),
                        existing?.let(FormCodec::expenseToForm) ?: FormCodec.expenseDefaults(category),
                    )
                }
            }
            _ui.update {
                it.copy(
                    title = (if (id > 0) "Edit " else "Add ") +
                        (if (title.length > 1 && title[1].isLowerCase()) title.replaceFirstChar { c -> c.lowercase() } else title),
                    specs = specs, values = values, isNew = id == 0L, loading = false,
                    supportsAmfiSearch = kind == EditorKind.ASSET && typeName == AssetType.MUTUAL_FUND.name,
                )
            }
        }
    }

    fun onChange(key: String, value: String) = _ui.update {
        it.copy(values = it.values + (key to value), errors = it.errors - key)
    }

    fun save() {
        val state = _ui.value
        val errors = FormCodec.validate(state.specs, state.values)
        if (errors.isNotEmpty()) { _ui.update { it.copy(errors = errors) }; return }
        _ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            val v = state.values
            when (kind) {
                EditorKind.ASSET -> repo.save(FormCodec.formToAsset(AssetType.valueOf(typeName), id, v))
                EditorKind.LIABILITY -> repo.save(FormCodec.formToLiability(LiabilityType.valueOf(typeName), id, v))
                EditorKind.INSURANCE -> repo.save(FormCodec.formToInsurance(InsuranceType.valueOf(typeName), id, v))
                // linked investments are set on the goal page, not in this form: keep them
                EditorKind.GOAL -> repo.save(FormCodec.formToGoal(id, v).copy(links = if (id > 0) repo.goal(id)?.links.orEmpty() else emptyList()))
                EditorKind.EXPENSE -> {
                    val createdOn = (if (id > 0) repo.expense(id)?.createdOn else null) ?: LocalDate.now()
                    repo.save(FormCodec.formToExpense(id, v, createdOn))
                }
            }
            _ui.update { it.copy(saving = false, done = true) }
        }
    }

    fun delete() = viewModelScope.launch {
        if (id > 0) when (kind) {
            EditorKind.ASSET -> repo.deleteAsset(id)
            EditorKind.LIABILITY -> repo.deleteLiability(id)
            EditorKind.INSURANCE -> repo.deletePolicy(id)
            EditorKind.GOAL -> repo.deleteGoal(id)
            EditorKind.EXPENSE -> repo.deleteExpense(id)
        }
        _ui.update { it.copy(done = true) }
    }

    // ------------------------------------------------------------------ AMFI scheme search

    fun searchSchemes(q: String) {
        _ui.update { it.copy(schemeQuery = q, schemeError = null) }
        searchJob?.cancel()
        if (q.trim().length < 3) { _ui.update { it.copy(schemeResults = emptyList(), schemeSearching = false) }; return }
        searchJob = viewModelScope.launch {
            delay(300)
            _ui.update { it.copy(schemeSearching = true) }
            runCatching { amfi.search(q) }
                .onSuccess { r -> _ui.update { it.copy(schemeResults = r, schemeSearching = false) } }
                .onFailure { e -> _ui.update { it.copy(schemeSearching = false, schemeError = "Couldn't load AMFI list: ${e.message}") } }
        }
    }

    fun pickScheme(s: AmfiScheme) = _ui.update {
        val amc = s.name.substringBefore(" ").let { first -> if (first.length > 2) first else "" }
        it.copy(
            values = it.values + mapOf(
                K.NAME to s.name, X.SCHEME_CODE to s.code, K.PRICE to FormCodec.plain(s.nav), X.NAV_DATE to s.date,
                X.PLAN to if (s.name.contains("Direct", true)) "Direct" else "Regular",
                X.MF_OPTION to if (s.name.contains("IDCW", true) || s.name.contains("Dividend", true)) "IDCW" else "Growth",
            ) + (if (it.values[K.INSTITUTION].isNullOrBlank() && amc.isNotEmpty()) mapOf(K.INSTITUTION to amc) else emptyMap()),
            schemeResults = emptyList(), schemeQuery = "",
            errors = it.errors - K.NAME,
        )
    }
}
