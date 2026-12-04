// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2017, 2018, 2020-2024 Uwe Trottmann
package com.battlelancer.seriesguide.jobs.episodes

import android.content.Context
import android.text.format.DateUtils
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.shows.database.SgEpisode2Numbers
import com.battlelancer.seriesguide.shows.episodes.EpisodeFlags
import com.battlelancer.seriesguide.shows.episodes.EpisodeTools

class ShowWatchedJob(
    showId: Long,
    flagValue: Int, currentTime: Long
) : ShowBaseJob(showId, flagValue, JobAction.EPISODE_WATCHED_FLAG) {

    private val currentTimePlusOneHour: Long

    init {
        currentTimePlusOneHour = currentTime + DateUtils.HOUR_IN_MILLIS
    }

    override fun getLastWatchedEpisodeId(context: Context): Long {
        return if (EpisodeTools.isUnwatched(flagValue)) {
            0L /* just reset */
        } else {
            -1L /* we don't care */
        }
    }

    override fun applyDatabaseChanges(
        context: Context,
        episodes: List<SgEpisode2Numbers>
    ): Boolean {
        val helper = SgRoomDatabase.getInstance(context).sgEpisode2Helper()
        val rowsUpdated: Int = when (flagValue) {
            EpisodeFlags.UNWATCHED -> helper.setShowNotWatchedAndRemovePlays(showId)
            EpisodeFlags.WATCHED -> helper.setShowWatchedAndAddPlay(showId, currentTimePlusOneHour)
            else -> {
                // Note: Skip not supported for whole show.
                throw IllegalArgumentException("Flag value not supported")
            }
        }
        return rowsUpdated >= 0 // -1 means error
    }

    override fun getAffectedEpisodes(context: Context): List<SgEpisode2Numbers> {
        val helper = SgRoomDatabase.getInstance(context).sgEpisode2Helper()
        return if (EpisodeTools.isUnwatched(flagValue)) {
            // set unwatched
            // include watched or skipped episodes
            helper.getWatchedOrSkippedEpisodeNumbersOfShow(showId)
        } else {
            // set watched or skipped
            // do NOT mark watched episodes again to avoid trakt adding a new watch
            // only mark episodes that have been released until within the hour
            helper.getNotWatchedOrSkippedEpisodeNumbersOfShow(
                showId,
                currentTimePlusOneHour
            )
        }
    }

    /**
     * Note: this should mirror the planned database changes in [applyDatabaseChanges].
     */
    override fun getPlaysForNetworkJob(plays: Int): Int {
        if (flagValue == EpisodeFlags.SKIPPED) {
            // Note: Skip not supported for whole show.
            throw IllegalArgumentException("Flag value not supported")
        }
        return super.getPlaysForNetworkJob(plays)
    }
}
