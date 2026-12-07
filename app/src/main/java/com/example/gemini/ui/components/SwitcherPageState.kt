package com.example.gemini.ui.components

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Small state bridge for the two fork pages whose data otherwise lives only inside their own
 * composables. The floating switcher's page overview reads these to show the same live status
 * lines as upstream ("where you left Files", "what the Run page is doing").
 */
object SwitcherPageState {

    enum class RunStatus { RUNNING, SUCCEEDED, FAILED, STOPPED }

    data class RunEntry(val name: String, val status: RunStatus, val startedAt: Long)

    /** Folder currently open in FilesScreen ("~" until it has been opened). */
    val filesPath = MutableStateFlow<String?>("~")

    private val _runs = MutableStateFlow<List<RunEntry>>(emptyList())
    val runs: StateFlow<List<RunEntry>> = _runs.asStateFlow()

    /** The Run screen starts one command at a time; keep it in the list so the overview can show it. */
    fun startRun(name: String) {
        val entry = RunEntry(name, RunStatus.RUNNING, System.currentTimeMillis())
        _runs.value = listOf(entry) + _runs.value.filter { it.status != RunStatus.RUNNING }
    }

    fun finishRun(status: RunStatus) {
        val current = _runs.value
        if (current.isEmpty()) return
        _runs.value = current.mapIndexed { index, entry ->
            if (index == 0 && entry.status == RunStatus.RUNNING) entry.copy(status = status) else entry
        }
    }
}
