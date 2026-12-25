package com.maxrave.simpmusic.viewModel

import androidx.lifecycle.viewModelScope
import com.eygraber.uri.Uri
import com.maxrave.domain.repository.ImportProgress
import com.maxrave.domain.repository.ImportRepository
import com.maxrave.logger.LogLevel
import com.maxrave.simpmusic.utils.OpenPulseSite
import com.maxrave.simpmusic.utils.PublishedCharts
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.import_invalid_file
import simpmusic.composeapp.generated.resources.op_charts_not_loaded

/**
 * Drives an import of a file produced by the OpenPulse tools page, or of charts published on the website.
 *
 * The picked file is read here rather than in the repository because only the app module knows
 * what a picked file is: a content Uri on Android, a plain path on Desktop. [readPickedFile] opens
 * either, the same way restoreNative opens a backup.
 */
class ImportViewModel(
    private val importRepository: ImportRepository,
) : BaseViewModel() {
    private val _importState: MutableStateFlow<ImportProgress?> = MutableStateFlow(null)

    /** `null` while idle; otherwise the latest step of the running or finished import. */
    val importState: StateFlow<ImportProgress?> = _importState.asStateFlow()

    private val _offeredCharts: MutableStateFlow<PublishedCharts?> = MutableStateFlow(null)

    /** Charts a link asked for, waiting for the user to add them. */
    val offeredCharts: StateFlow<PublishedCharts?> = _offeredCharts.asStateFlow()

    private var importJob: Job? = null

    fun import(uri: Uri) {
        importJob?.cancel()
        importJob =
            viewModelScope.launch {
                _importState.value = ImportProgress.Preparing
                val invalidFileMessage = getString(Res.string.import_invalid_file)
                val json =
                    withContext(Dispatchers.IO) {
                        runCatching { readPickedFile(uri).decodeToString() }
                    }.getOrElse { throwable ->
                        log("import: cannot read picked file - ${throwable.message}", LogLevel.WARN)
                        _importState.value = ImportProgress.Error(invalidFileMessage)
                        return@launch
                    }
                importRepository.import(json, invalidFileMessage).collect { progress ->
                    _importState.value = progress
                }
            }
    }

    /** Looks up charts by the id in their link, then asks through [offeredCharts]. */
    fun offerCharts(id: String?) {
        importJob?.cancel()
        _importState.value = null
        _offeredCharts.value = null
        importJob =
            viewModelScope.launch {
                val charts = OpenPulseSite.chartsId(id)?.let { OpenPulseSite.charts(it) }
                if (charts != null) _offeredCharts.value = charts else makeToast(getString(Res.string.op_charts_not_loaded))
            }
    }

    fun addOfferedCharts() {
        val charts = _offeredCharts.value ?: return
        _offeredCharts.value = null
        importJob =
            viewModelScope.launch {
                _importState.value = ImportProgress.Preparing
                val notLoaded = getString(Res.string.op_charts_not_loaded)
                val file = OpenPulseSite.chartsFile(charts.id)
                if (file == null) {
                    _importState.value = ImportProgress.Error(notLoaded)
                } else {
                    importRepository.import(file, notLoaded).collect { _importState.value = it }
                }
            }
    }

    /** Back to idle, which is what dismisses the progress/result dialog. */
    fun dismiss() {
        importJob?.cancel()
        importJob = null
        _importState.value = null
        _offeredCharts.value = null
    }
}
