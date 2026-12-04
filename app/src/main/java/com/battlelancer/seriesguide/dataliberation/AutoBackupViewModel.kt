// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2020 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.dataliberation

import android.app.Application
import android.content.Context
import android.text.format.DateUtils
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.battlelancer.seriesguide.dataliberation.JsonExportTask.Export
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * View model that checks for available backup files.
 */
class AutoBackupViewModel(application: Application) : BaseDataLiberationViewModel(application) {

    val copiesFiles = MutableStateFlow(BackupFileNames("", "", "", "", visible = false))

    /** Time string of the available backup, or null if no backup is available. */
    val availableBackupLiveData = MutableLiveData<String?>()

    fun updateAvailableBackupData() = viewModelScope.launch(Dispatchers.IO) {
        val backupShows = AutoBackupTools.getLatestBackupOrNull(
            Export.Shows, getApplication()
        )
        val backupLists = AutoBackupTools.getLatestBackupOrNull(
            Export.Lists, getApplication()
        )
        val backupMovies = AutoBackupTools.getLatestBackupOrNull(
            Export.Movies, getApplication()
        )

        // All three files required.
        if (backupShows == null || backupLists == null || backupMovies == null) {
            availableBackupLiveData.postValue(null)
            return@launch
        }

        // All three files must have same time stamp.
        if (backupShows.timestamp != backupLists.timestamp
            || backupShows.timestamp != backupMovies.timestamp) {
            availableBackupLiveData.postValue(null)
            return@launch
        }

        val availableBackupTimeString = DateUtils.getRelativeDateTimeString(
            getApplication(),
            backupShows.timestamp,
            DateUtils.SECOND_IN_MILLIS,
            DateUtils.DAY_IN_MILLIS,
            0
        )

        availableBackupLiveData.postValue(availableBackupTimeString.toString())
    }

    fun updateCopiesFileNames() {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()

            val visible = BackupSettings.isCreateCopyOfAutoBackup(context)
            copiesFiles.value = if (!visible) {
                BackupFileNames(null, null, null, "", visible = false)
            } else {
                resolveBackupFileNames(visible = true) { ctx, export ->
                    BackupSettings.getExportFileUri(ctx, export, isAutoBackup = true)
                }
            }
        }
    }

    fun runImportTask() {
        val context: Context = getApplication()
        runImportTask { JsonImportTask(context) }
    }

}