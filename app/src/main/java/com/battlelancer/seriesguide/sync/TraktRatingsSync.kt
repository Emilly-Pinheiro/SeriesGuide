// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2017 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.sync

import android.text.format.DateUtils
import androidx.preference.PreferenceManager
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.traktapi.TraktSettings
import com.battlelancer.seriesguide.traktapi.TraktTools4.TraktNonNullResponse
import com.battlelancer.seriesguide.traktapi.TraktTools4.TraktNonNullResponse.Success
import com.battlelancer.seriesguide.util.TimeTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.threeten.bp.OffsetDateTime
import timber.log.Timber

/**
 * Downloads ratings for shows, episodes and movies from Trakt.
 */
class TraktRatingsSync(
    private val traktSync: TraktSync
) {
    private val context = traktSync.context

    /**
     * Downloads Trakt show ratings and applies the latest ones to the database.
     *
     * To apply all ratings, set [TraktSettings.KEY_LAST_SHOWS_RATED_AT] to 0.
     */
    fun downloadForShows(ratedAt: OffsetDateTime?): Boolean = downloadRatings(
        logTag = "downloadForShows",
        ratedAt = ratedAt,
        lastRatedAt = TraktSettings.getLastShowsRatedAt(context),
        lastRatedAtPrefKey = TraktSettings.KEY_LAST_SHOWS_RATED_AT,
        fetchRatings = { traktSync.traktTools.getRatingsOfShows(traktSync = traktSync.sync) },
        getTmdbId = { it.show?.ids?.tmdb },
        getRating = { it.rating?.value },
        getRatedAt = { it.rated_at },
        updateDb = { SgRoomDatabase.getInstance(context).sgShow2Helper().updateUserRatings(it) }
    )

    /**
     * Downloads Trakt episode ratings and applies the latest ones to the database.
     *
     * To apply all ratings, set [TraktSettings.KEY_LAST_EPISODES_RATED_AT] to 0.
     */
    fun downloadForEpisodes(ratedAt: OffsetDateTime?): Boolean = downloadRatings(
        logTag = "downloadForEpisodes",
        ratedAt = ratedAt,
        lastRatedAt = TraktSettings.getLastEpisodesRatedAt(context),
        lastRatedAtPrefKey = TraktSettings.KEY_LAST_EPISODES_RATED_AT,
        fetchRatings = { traktSync.traktTools.getRatingsOfEpisodes(traktSync = traktSync.sync) },
        getTmdbId = { it.episode?.ids?.tmdb },
        getRating = { it.rating?.value },
        getRatedAt = { it.rated_at },
        updateDb = { SgRoomDatabase.getInstance(context).sgEpisode2Helper().updateUserRatings(it) }
    )

    /**
     * Downloads Trakt movie ratings and applies the latest ones to the database.
     *
     * To apply all ratings, set [TraktSettings.KEY_LAST_MOVIES_RATED_AT] to 0.
     */
    fun downloadForMovies(ratedAt: OffsetDateTime?): Boolean = downloadRatings(
        logTag = "downloadForMovies",
        ratedAt = ratedAt,
        lastRatedAt = TraktSettings.getLastMoviesRatedAt(context),
        lastRatedAtPrefKey = TraktSettings.KEY_LAST_MOVIES_RATED_AT,
        fetchRatings = { traktSync.traktTools.getRatingsOfMovies(traktSync = traktSync.sync) },
        getTmdbId = { it.movie?.ids?.tmdb },
        getRating = { it.rating?.value },
        getRatedAt = { it.rated_at },
        updateDb = { SgRoomDatabase.getInstance(context).movieHelper().updateUserRatings(it) }
    )

    private inline fun <T> downloadRatings(
        logTag: String,
        ratedAt: OffsetDateTime?,
        lastRatedAt: Long,
        lastRatedAtPrefKey: String,
        crossinline fetchRatings: suspend () -> TraktNonNullResponse<List<T>>,
        getTmdbId: (T) -> Int?,
        getRating: (T) -> Int?,
        getRatedAt: (T) -> OffsetDateTime?,
        updateDb: (Map<Int, Int>) -> Unit
    ): Boolean {
        if (ratedAt == null) {
            Timber.e("%s: null rated_at", logTag)
            return false
        }

        if (!TimeTools.isAfterMillis(ratedAt, lastRatedAt)) {
            // not initial sync, no ratings have changed
            Timber.d("%s: no changes since %tF %tT", logTag, lastRatedAt, lastRatedAt)
            return true
        }

        val ratedItems: List<T> = runBlocking(Dispatchers.Default) {
            when (val response = fetchRatings()) {
                is Success -> response.data
                else -> null
            }
        } ?: return false

        if (ratedItems.isEmpty()) {
            Timber.d("%s: no ratings on trakt", logTag)
            return true
        }

        // Trakt last activity rated_at timestamp is set after the rating timestamp
        // so include ratings that are a little older
        val ratedAtThreshold = lastRatedAt - 5 * DateUtils.MINUTE_IN_MILLIS

        // go through ratings, latest first (Trakt sends in that order)
        val tmdbIdsToRatings: MutableMap<Int, Int> = HashMap()
        for (item in ratedItems) {
            val rating = getRating(item) ?: continue
            val tmdbId = getTmdbId(item) ?: continue
            val ratedAtTrakt = getRatedAt(item)
            if (ratedAtTrakt != null &&
                TimeTools.isBeforeMillis(ratedAtTrakt, ratedAtThreshold)) {
                // no need to apply older ratings again
                break
            }
            // if an item does not exist, this update will do nothing
            tmdbIdsToRatings[tmdbId] = rating
        }

        // apply database updates
        updateDb(tmdbIdsToRatings)

        // save last rated instant
        val ratedAtTime = ratedAt.toInstant().toEpochMilli()
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putLong(lastRatedAtPrefKey, ratedAtTime)
            .apply()

        Timber.d("%s: success, last rated_at %tF %tT", logTag, ratedAtTime, ratedAtTime)
        return true
    }
}