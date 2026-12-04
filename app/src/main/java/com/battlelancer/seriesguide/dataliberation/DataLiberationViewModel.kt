// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2021 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.dataliberation

import android.app.Application
import android.content.Context
import androidx.lifecycle.viewModelScope
import com.battlelancer.seriesguide.dataliberation.JsonExportTask.Export
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * A [BaseDataLiberationViewModel] that also can run and report progress for an export task and
 * keeps track of import files.
 */
class DataLiberationViewModel(application: Application) : BaseDataLiberationViewModel(application),
    JsonExportTask.OnTaskProgressListener {

    data class ExportProgressUiState(val total: Int, val completed: Int)

    val exportProgressState = MutableStateFlow(ExportProgressUiState(0, 0))
    val importFiles = MutableStateFlow(BackupFileNames("", "", "", ""))

    fun updateImportFileNames() {
        viewModelScope.launch(Dispatchers.IO) {
            importFiles.value = resolveBackupFileNames { ctx, export ->
                BackupSettings.getImportFileUriOrExportFileUri(ctx, export)
            }
        }
    }

    fun runExportTask(export: Export, isFullDump: Boolean) {
        setInProgress(true)

        val context: Context = getApplication()
        val exportTask = JsonExportTask(
            context,
            this,
            isFullDump
        )
        viewModelScope.launch(Dispatchers.Default) {
            exportTask.run(export)
        }
    }

    override fun onProgressUpdate(total: Int, completed: Int) {
        exportProgressState.value = ExportProgressUiState(total, completed)
    }

    fun runImportTask(
        importShows: Boolean,
        importLists: Boolean,
        importMovies: Boolean
    ) {
        val context: Context = getApplication()
        runImportTask {
            JsonImportTask(
                context,
                importShows,
                importLists,
                importMovies
            )
        }
    }

}