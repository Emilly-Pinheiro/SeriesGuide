// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2019-2024 Uwe Trottmann

package com.battlelancer.seriesguide.jobs.episodes

import android.content.Context
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.shows.database.SgEpisode2Numbers
import com.battlelancer.seriesguide.shows.episodes.EpisodeFlags

/**
 * Set episodes watched up to (== including) a specific one excluding those with no release date.
 */
class EpisodeWatchedUpToJob(
    override val showId: Long,
    private val episodeFirstAired: Long,
    private val episodeNumber: Int
) : BaseEpisodesJob(EpisodeFlags.WATCHED, JobAction.EPISODE_WATCHED_FLAG) {

    override fun applyDatabaseChanges(
        context: Context,
        episodes: List<SgEpisode2Numbers>
    ): Boolean {
        val rowsUpdated = SgRoomDatabase.getInstance(context).sgEpisode2Helper()
            .setWatchedUpToAndAddPlay(showId, episodeFirstAired, episodeNumber)
        return rowsUpdated >= 0 // -1 means error
    }

    override fun getAffectedEpisodes(context: Context): List<SgEpisode2Numbers> {
        return SgRoomDatabase.getInstance(context).sgEpisode2Helper()
            .getEpisodeNumbersForWatchedUpTo(showId, episodeFirstAired, episodeNumber)
    }
}
