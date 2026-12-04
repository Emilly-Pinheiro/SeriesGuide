// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2017 Uwe Trottmann <uwe@uwetrottmann.com>
package com.battlelancer.seriesguide.jobs.episodes

import android.content.Context
import com.battlelancer.seriesguide.appwidget.ListWidgetProvider
import com.battlelancer.seriesguide.jobs.BaseFlagJob
import com.battlelancer.seriesguide.jobs.EpisodeInfo
import com.battlelancer.seriesguide.jobs.SgJobInfo
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.shows.database.SgEpisode2Numbers
import com.battlelancer.seriesguide.shows.episodes.EpisodeFlags
import com.battlelancer.seriesguide.shows.episodes.EpisodeTools
import com.battlelancer.seriesguide.shows.history.SgActivityHelper
import com.battlelancer.seriesguide.shows.tools.LatestEpisodeUpdateTask
import com.google.flatbuffers.FlatBufferBuilder

abstract class BaseEpisodesJob(
    protected val flagValue: Int,
    action: JobAction
) : BaseFlagJob(action) {

    private lateinit var affectedEpisodes: List<SgEpisode2Numbers>

    protected abstract val showId: Long

    override fun supportsHexagon(): Boolean {
        return true
    }

    override fun supportsTrakt(): Boolean {
        /* No need to create network job for skipped episodes, not supported by trakt.
        Note that a network job might still be created if hexagon is connected. */
        return !EpisodeTools.isSkipped(flagValue)
    }

    override suspend fun prepareData(context: Context): Boolean {
        if (!prepareScopeData(context)) {
            return false
        }
        affectedEpisodes = getAffectedEpisodes(context)
        return true
    }

    protected open fun prepareScopeData(context: Context): Boolean = true

    override suspend fun applyDatabaseChanges(context: Context): Boolean {
        val isSuccessful = applyDatabaseChanges(context, affectedEpisodes)
        if (isSuccessful && action == JobAction.EPISODE_WATCHED_FLAG) {
            // set a new last watched episode
            // set last watched time to now if marking as watched or skipped
            val unwatched = EpisodeTools.isUnwatched(flagValue)
            updateLastWatched(context, getLastWatchedEpisodeId(context), !unwatched)

            // Add or remove activity entries
            updateActivity(context, affectedEpisodes)

            ListWidgetProvider.notifyDataChanged(context)
        }
        return isSuccessful
    }

    protected abstract fun applyDatabaseChanges(
        context: Context,
        episodes: List<SgEpisode2Numbers>
    ): Boolean

    /**
     * Note: Ensure episodes are ordered by season number (lowest first),
     * then episode number (lowest first).
     */
    protected abstract fun getAffectedEpisodes(context: Context): List<SgEpisode2Numbers>

    /**
     * Returns the last watched episode ID to store for the show after a watched-flag change.
     * Defaults to -1 (do not change).
     */
    protected open fun getLastWatchedEpisodeId(context: Context): Long = -1L

    /**
     * Returns the number of plays to upload to Cloud (Trakt currently not supported)
     * based on the current number of plays (before [applyLocalChanges]).
     */
    protected open fun getPlaysForNetworkJob(plays: Int): Int {
        return when (action) {
            JobAction.EPISODE_COLLECTION -> plays
            JobAction.EPISODE_WATCHED_FLAG -> when (flagValue) {
                EpisodeFlags.SKIPPED -> plays
                EpisodeFlags.WATCHED -> plays + 1
                EpisodeFlags.UNWATCHED -> 0
                else -> throw IllegalArgumentException("Flag value not supported")
            }
            else -> throw IllegalArgumentException("Action $action not supported")
        }
    }

    /**
     * Store affected episodes for network job.
     */
    override fun prepareNetworkJob(context: Context): ByteArray? {
        val builder = FlatBufferBuilder(0)

        val episodeInfos = IntArray(affectedEpisodes.size)
        for (i in affectedEpisodes.indices) {
            val episode = affectedEpisodes[i]
            val newPlays = getPlaysForNetworkJob(episode.plays)
            episodeInfos[i] = EpisodeInfo
                .createEpisodeInfo(builder, episode.season, episode.episodenumber, newPlays)
        }

        val episodesVector = SgJobInfo.createEpisodesVector(builder, episodeInfos)
        val jobInfo = SgJobInfo.createSgJobInfo(builder, flagValue, episodesVector, 0, 0, showId)

        builder.finish(jobInfo)
        return builder.sizedByteArray()
    }

    /**
     * Set last watched episode and/or last watched time of a show, then update the episode shown as
     * next.
     *
     * @param lastWatchedEpisodeId The last watched episode for a show to save to the database. -1
     * for no-op.
     * @param setLastWatchedToNow Whether to set the last watched time of a show to now.
     */
    protected fun updateLastWatched(
        context: Context,
        lastWatchedEpisodeId: Long, setLastWatchedToNow: Boolean
    ) {
        if (lastWatchedEpisodeId != -1L || setLastWatchedToNow) {
            SgRoomDatabase.getInstance(context).sgShow2Helper()
                .updateLastWatchedEpisodeIdAndTime(
                    showId, lastWatchedEpisodeId,
                    setLastWatchedToNow
                )
        }
        LatestEpisodeUpdateTask.updateLatestEpisodeFor(context, showId)
    }

    /**
     * Add or remove watch activity entries for episodes. Only used for watch jobs.
     *
     * Reverses order from [getAffectedEpisodes] to have highest number and season appear first.
     */
    protected fun updateActivity(context: Context, episodes: List<SgEpisode2Numbers>) {
        val showTmdbIdOrZero =
            SgRoomDatabase.getInstance(context).sgShow2Helper().getShowTmdbId(showId)

        val episodeTmdbIds = episodes.mapNotNull { it.tmdbId }

        if (showTmdbIdOrZero == 0 && episodeTmdbIds.isEmpty()) return

        if (EpisodeTools.isWatched(flagValue)) {
            SgActivityHelper.addActivitiesForEpisodes(
                context,
                showTmdbIdOrZero,
                episodeTmdbIds.reversed()
            )
        } else if (EpisodeTools.isUnwatched(flagValue)) {
            SgActivityHelper.removeActivitiesForEpisodes(context, episodeTmdbIds)
        }
    }
}
