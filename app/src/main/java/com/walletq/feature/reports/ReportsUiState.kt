package com.walletq.feature.reports

import com.walletq.core.model.TagMatchMode
import com.walletq.core.model.TransactionTag
import com.walletq.core.model.report.FinancialReportSnapshot
import com.walletq.core.model.report.ReportingPeriodPreset

data class ReportsUiState(
    val isLoading: Boolean = true,
    val selectedPreset: ReportingPeriodPreset = ReportingPeriodPreset.THIS_MONTH,
    val customStartEpochMs: Long? = null,
    val customEndEpochMs: Long? = null,
    val selectedCurrencyCode: String? = null,
    val availableTags: List<TransactionTag> = emptyList(),
    val selectedTagIds: Set<String> = emptySet(),
    val tagMatchMode: TagMatchMode = TagMatchMode.ANY,
    val activeProfileName: String = "Personal",
    val report: FinancialReportSnapshot? = null,
    val errorMessage: String? = null,
    val validationMessage: String? = null
)
