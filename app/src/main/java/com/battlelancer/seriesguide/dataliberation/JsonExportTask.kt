// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2013 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.dataliberation

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.annotation.VisibleForTesting
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.SgApp
import com.battlelancer.seriesguide.dataliberation.DataLiberationFragment.LiberationResultEvent
import com.battlelancer.seriesguide.lists.database.SgListHelper
import com.battlelancer.seriesguide.movies.database.MovieHelper
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.shows.database.SgEpisode2Helper
import com.battlelancer.seriesguide.shows.database.SgSeason2Helper
import com.battlelancer.seriesguide.shows.database.SgShow2Helper
import com.battlelancer.seriesguide.util.Errors
import com.battlelancer.seriesguide.util.TextTools
import com.google.gson.JsonParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.greenrobot.eventbus.EventBus
import timber.log.Timber
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Export the show database to a human-readable JSON file on external storage. By default meta-data
 * like descriptions, ratings, actors, etc. will not be included.
 *
 * @param isFullDump Whether to also export meta-data like descriptions, ratings, actors, etc.
 * Increases file size about 2-4 times.
 */
@Suppress("BlockingMethodInNonBlockingContext")
class JsonExportTask(
    context: Context,
    private val progressListener: OnTaskProgressListener?,
    private val isFullDump: Boolean,
    sgShow2Helper: SgShow2Helper,
    sgSeason2Helper: SgSeason2Helper,
    sgEpisode2Helper: SgEpisode2Helper,
    sgListHelper: SgListHelper,
    movieHelper: MovieHelper
) {

    constructor(
        context: Context,
        progressListener: OnTaskProgressListener?,
        isFullDump: Boolean,
    ) : this(
        context,
        progressListener,
        isFullDump,
        SgRoomDatabase.getInstance(context).sgShow2Helper(),
        SgRoomDatabase.getInstance(context).sgSeason2Helper(),
        SgRoomDatabase.getInstance(context).sgEpisode2Helper(),
        SgRoomDatabase.getInstance(context).sgListHelper(),
        SgRoomDatabase.getInstance(context).movieHelper()
    )

    private val context: Context = context.applicationContext
    private val streamExporter = JsonStreamExporter(
        sgShow2Helper,
        sgSeason2Helper,
        sgEpisode2Helper,
        sgListHelper,
        movieHelper
    )

    @VisibleForTesting
    var errorCause: String? = null
        private set

    /**
     * If set will use this file instead of opening via URI, which seems broken with Robolectric
     * (openFileDescriptor throws FileNotFoundException).
     */
    @VisibleForTesting
    var testExportFile: File? = null

    /**
     * Wraps [run] so it can be called from Java code.
     */
    fun launch(export: Export): Job {
        return SgApp.coroutineScope.launch {
            run(export)
        }
    }

    suspend fun run(export: Export): Int {
        return withContext(Dispatchers.IO) {
            val result = exportData(this, export)
            onPostExecute(result)
            return@withContext result
        }
    }

    private suspend fun onProgressUpdate(total: Int, completed: Int) {
        withContext(Dispatchers.Main) {
            progressListener?.onProgressUpdate(total, completed)
        }
    }

    private fun onPostExecute(result: Int) {
        val message: String
        val showIndefinite: Boolean
        when (result) {
            SUCCESS -> {
                message = context.getString(R.string.status_successful)
                showIndefinite = false
            }

            ERROR_FILE_ACCESS -> {
                message = TextTools.dotSeparate(
                    context,
                    R.string.status_failure,
                    R.string.status_failed_file_access
                )
                showIndefinite = true
            }

            else -> {
                message = context.getString(R.string.status_failure)
                showIndefinite = true
            }
        }
        EventBus.getDefault()
            .post(
                LiberationResultEvent(
                    TextTools.dotSeparate(context, message, errorCause),
                    showIndefinite
                )
            )
    }

    private suspend fun exportData(coroutineScope: CoroutineScope, export: Export): Int {
        var pfd: ParcelFileDescriptor? = null
        // try to export all data
        try {
            val testExportFile = testExportFile
            val out = if (testExportFile == null) {
                // ensure the user has selected a file
                val exportFileUri =
                    BackupSettings.getExportFileUri(context, export, isAutoBackup = false)
                        ?: return ERROR_FILE_ACCESS

                pfd = context.contentResolver.openFileDescriptor(exportFileUri, FILE_MODE)
                    ?: return ERROR_FILE_ACCESS

                FileOutputStream(pfd.fileDescriptor)
            } else {
                FileOutputStream(testExportFile)
            }

            streamExporter.writeJsonStream(
                coroutineScope = coroutineScope,
                export = export,
                isFullDump = isFullDump,
                out = out
            ) { total, done ->
                onProgressUpdate(total, done)
            }
        } catch (e: FileNotFoundException) {
            Timber.e(e, "File not found.")
            removeExportFileUri(export)
            errorCause = e.message
            return ERROR_FILE_ACCESS
        } catch (e: IOException) {
            Timber.e(e, "Failed to write to file.")
            removeExportFileUri(export)
            errorCause = e.message
            return ERROR_FILE_ACCESS
        } catch (e: SecurityException) {
            Timber.e(e, "No permission to access file.")
            removeExportFileUri(export)
            errorCause = e.message
            return ERROR_FILE_ACCESS
        } catch (e: JsonParseException) {
            Timber.e(e, "Failed to create JSON export.")
            errorCause = e.message
            return ERROR
        } catch (e: CancellationException) {
            Timber.e(e, "JSON export job cancelled.")
            errorCause = e.message
            return ERROR
        } catch (e: Exception) {
            // Only report unexpected errors.
            Errors.logAndReport("Export failed unexpectedly.", e)
            errorCause = e.message
            return ERROR
        } finally {
            // let the document provider know we're done.
            try {
                pfd?.close()
            } catch (ignored: IOException) {
            }
        }

        return SUCCESS
    }

    private fun removeExportFileUri(export: Export) {
        BackupSettings.storeExportFileUri(context, export, null, isAutoBackup = false)
    }

    @Throws(IOException::class)
    suspend fun writeJsonStreamShows(coroutineScope: CoroutineScope, out: OutputStream) {
        streamExporter.writeJsonStreamShows(coroutineScope, isFullDump, out, ::onProgressUpdate)
    }

    @Throws(IOException::class)
    suspend fun writeJsonStreamLists(coroutineScope: CoroutineScope, out: OutputStream) {
        streamExporter.writeJsonStreamLists(coroutineScope, out, ::onProgressUpdate)
    }

    @Throws(IOException::class)
    suspend fun writeJsonStreamMovies(coroutineScope: CoroutineScope, out: OutputStream) {
        streamExporter.writeJsonStreamMovies(coroutineScope, isFullDump, out, ::onProgressUpdate)
    }

    companion object {
        const val EXPORT_JSON_FILE_SHOWS = "seriesguide-shows-backup.json"
        const val EXPORT_JSON_FILE_LISTS = "seriesguide-lists-backup.json"
        const val EXPORT_JSON_FILE_MOVIES = "seriesguide-movies-backup.json"

        const val SUCCESS = 1
        private const val ERROR_FILE_ACCESS = 0
        private const val ERROR = -1

        /**
         * Use write + truncate ("wt") mode as some storage providers, like the Android local
         * storage provider, may not truncate files when just using write mode.
         *
         * An alternative would be to open the file in read + write ("rw") or write ("w") mode
         * and manually truncate it. But at least DAVx5 WebDAV-backed providers do not support
         * opening in read + write ("rw") mode or truncating in write mode ("Illegal seek" error).
         *
         * Also, truncating requires accessing the streams FileChannel, which is a seekable channel,
         * so does, according to API docs, require read + write mode. (Though at least the Android
         * local storage provider supports truncating in write mode.)
         */
        const val FILE_MODE = "wt"
    }

    interface OnTaskProgressListener {
        fun onProgressUpdate(total: Int, completed: Int)
    }

    sealed class Export(val name: String) {
        object Shows : Export("seriesguide-shows")
        object Lists : Export("seriesguide-lists")
        object Movies : Export("seriesguide-movies")

        companion object {
            val all: List<Export> = listOf(Shows, Lists, Movies)
        }
    }

    /**
     * Show status used when exporting data.
     * Compare with [com.battlelancer.seriesguide.shows.tools.ShowStatus].
     */
    object ShowStatusExport {
        const val IN_PRODUCTION = "in_production"
        const val PILOT = "pilot"
        const val CANCELED = "canceled"
        const val UPCOMING = "upcoming"
        const val CONTINUING = "continuing"
        const val ENDED = "ended"
        const val UNKNOWN = "unknown"
    }

    object ListItemTypesExport {
        const val MOVIE = "movie"
        const val SHOW = "show"
        const val TMDB_SHOW = "tmdb-show"
        const val SEASON = "season"
        const val EPISODE = "episode"

        /**
         * Special type only supported when importing and movie with that IMDB ID is in the
         * database already.
         */
        const val IMDB_MOVIE = "imdb-movie"
    }

}