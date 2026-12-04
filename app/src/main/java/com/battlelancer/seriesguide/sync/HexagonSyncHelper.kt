// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2026 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.sync

import android.content.Context
import com.battlelancer.seriesguide.util.Errors
import com.uwetrottmann.androidutils.AndroidUtils
import timber.log.Timber
import java.io.IOException

/**
 * Shared helpers for Hexagon cursor-paginated downloads and chunked batch uploads.
 */
object HexagonSyncHelper {

    enum class PaginatedDownloadResult {
        SUCCESS,
        EMPTY_FIRST_PAGE,
        FAILED;

        val isSuccess: Boolean
            get() = this != FAILED
    }

    /**
     * Downloads all cursor-paginated pages from a Hexagon endpoint, checking authentication
     * (and optionally network connectivity) before each page and reporting IO/JSON errors.
     *
     * Stops when the server returns no cursor or an empty page, or immediately with
     * [PaginatedDownloadResult.FAILED] if [onPage] returns `false`.
     */
    inline fun <S, R, T> downloadPaginated(
        context: Context,
        action: String,
        checkNetwork: Boolean,
        nullResponseIsError: Boolean,
        serviceProvider: () -> S?,
        executePage: (service: S, cursor: String?) -> R?,
        extractItems: (R) -> List<T>?,
        extractCursor: (R) -> String?,
        onPage: (items: List<T>) -> Boolean
    ): PaginatedDownloadResult {
        var cursor: String? = null
        var hasMore = true
        var onFirstPage = true

        while (hasMore) {
            if (checkNetwork && !AndroidUtils.isNetworkConnected(context)) {
                Timber.e("%s: no network connection", action)
                return PaginatedDownloadResult.FAILED
            }

            val items: List<T>?
            try {
                // get service each time to check if auth was removed
                val service = serviceProvider() ?: return PaginatedDownloadResult.FAILED
                val response = executePage(service, cursor)
                if (response == null) {
                    if (nullResponseIsError) {
                        Timber.e("%s: response was null", action)
                        return PaginatedDownloadResult.FAILED
                    } else {
                        Timber.d("%s: response was null, done here", action)
                        break
                    }
                }

                items = extractItems(response)
                val nextCursor = extractCursor(response)
                if (!nextCursor.isNullOrEmpty()) {
                    cursor = nextCursor
                } else {
                    hasMore = false
                }
            } catch (e: IOException) {
                Errors.logAndReportHexagon(action, e)
                return PaginatedDownloadResult.FAILED
            } catch (e: IllegalArgumentException) {
                // Note: JSON parser may throw IllegalArgumentException.
                Errors.logAndReportHexagon(action, e)
                return PaginatedDownloadResult.FAILED
            }

            if (items.isNullOrEmpty()) {
                return if (onFirstPage) {
                    PaginatedDownloadResult.EMPTY_FIRST_PAGE
                } else {
                    PaginatedDownloadResult.SUCCESS
                }
            }
            onFirstPage = false

            if (!onPage(items)) {
                return PaginatedDownloadResult.FAILED
            }
        }

        return PaginatedDownloadResult.SUCCESS
    }

    /**
     * Uploads [items] to Hexagon in chunks of at most [maxBatchSize], re-checking authentication
     * before each chunk and reporting IO errors.
     */
    inline fun <S, T> uploadInBatches(
        items: List<T>,
        maxBatchSize: Int,
        action: String,
        serviceProvider: () -> S?,
        uploadChunk: (service: S, chunk: List<T>) -> Unit
    ): Boolean {
        for (chunk in items.chunked(maxBatchSize)) {
            try {
                // get service each time to check if auth was removed
                val service = serviceProvider() ?: return false
                uploadChunk(service, chunk)
            } catch (e: IOException) {
                Errors.logAndReportHexagon(action, e)
                return false
            }
        }
        return true
    }
}
