// Copyright 2023 Uwe Trottmann
// SPDX-License-Identifier: GPL-3.0-or-later

package com.battlelancer.seriesguide.jobs

import android.content.Context
import com.battlelancer.seriesguide.backend.HexagonTools
import com.battlelancer.seriesguide.jobs.episodes.JobAction
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.shows.episodes.EpisodeTools
import com.battlelancer.seriesguide.sync.HexagonEpisodeSync
import com.uwetrottmann.seriesguide.backend.episodes.model.SgCloudEpisode
import com.uwetrottmann.seriesguide.backend.episodes.model.SgCloudEpisodeList

class HexagonEpisodeJob(
    private val hexagonTools: HexagonTools,
    action: JobAction,
    jobInfo: SgJobInfo
) : BaseNetworkEpisodeJob(action, jobInfo) {

    override fun execute(context: Context): NetworkJobResult {
        val showTmdbIdOrZero = SgRoomDatabase.getInstance(context).sgShow2Helper()
            .getShowTmdbId(jobInfo.showId())
        if (showTmdbIdOrZero <= 0) {
            // Can't run this job (for now), report error and remove.
            return buildResult(context, ERROR_HEXAGON_CLIENT)
        }

        val uploadWrapper = SgCloudEpisodeList()
        uploadWrapper.showTmdbId = showTmdbIdOrZero

        // upload in small batches
        val batches = getEpisodesForHexagon()
            .chunked(HexagonEpisodeSync.MAX_BATCH_SIZE)
        for (batch in batches) {
            uploadWrapper.episodes = batch

            val resultCode = executeHexagonCall(
                action = "save episodes",
                serviceProvider = { hexagonTools.episodesService },
                call = { it.saveSgEpisodes(uploadWrapper).execute() }
            )
            if (resultCode != SUCCESS) {
                return buildResult(context, resultCode)
            }
        }
        return buildResult(context, SUCCESS)
    }

    /**
     * Builds a list of episodes ready to upload to hexagon. However, the show id is not set.
     * It should be set in the wrapping entity.
     */
    private fun getEpisodesForHexagon(): List<SgCloudEpisode> {
        val isWatchedNotCollected = when (action) {
            JobAction.EPISODE_WATCHED_FLAG -> true
            JobAction.EPISODE_COLLECTION -> false
            else -> throw IllegalArgumentException("Action $action not supported.")
        }

        val episodes: MutableList<SgCloudEpisode> = ArrayList()
        for (i in 0 until jobInfo.episodesLength()) {
            val episodeInfo = jobInfo.episodes(i)

            val episode = SgCloudEpisode()
            episode.seasonNumber = episodeInfo.season()
            episode.episodeNumber = episodeInfo.number()
            if (isWatchedNotCollected) {
                episode.watchedFlag = jobInfo.flagValue()
                // Always upload (regardless if watched, skipped or not watched).
                // Also ensures legacy data slowly adds the new plays field.
                episode.plays = episodeInfo.plays()
            } else {
                episode.isInCollection = EpisodeTools.isCollected(jobInfo.flagValue())
            }
            episodes.add(episode)
        }
        return episodes
    }
}