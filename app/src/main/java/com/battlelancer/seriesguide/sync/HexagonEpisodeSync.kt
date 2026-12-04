// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2017 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.sync

import android.content.Context
import com.battlelancer.seriesguide.backend.HexagonTools
import com.battlelancer.seriesguide.backend.settings.HexagonSettings
import com.battlelancer.seriesguide.shows.database.SgEpisode2CollectedUpdateByNumber
import com.battlelancer.seriesguide.shows.database.SgEpisode2Helper
import com.battlelancer.seriesguide.shows.database.SgEpisode2WatchedUpdateByNumber
import com.battlelancer.seriesguide.shows.database.SgShow2Helper
import com.battlelancer.seriesguide.shows.database.ShowLastWatchedInfo
import com.battlelancer.seriesguide.shows.episodes.EpisodeTools
import com.battlelancer.seriesguide.sync.HexagonSyncHelper.PaginatedDownloadResult
import com.google.api.client.util.DateTime
import com.uwetrottmann.seriesguide.backend.episodes.model.Episode
import com.uwetrottmann.seriesguide.backend.episodes.model.SgCloudEpisode
import com.uwetrottmann.seriesguide.backend.episodes.model.SgCloudEpisodeList
import timber.log.Timber

class HexagonEpisodeSync(
    private val context: Context,
    private val hexagonTools: HexagonTools,
    private val dbEpisodeHelper: SgEpisode2Helper,
    private val dbShowHelper: SgShow2Helper
) {
    /**
     * Downloads all episodes changed since the last time this was called and applies changes to
     * the database.
     */
    fun downloadChangedFlags(tmdbIdsToShowIds: Map<Int, Long>): Boolean {
        val currentTime = System.currentTimeMillis()
        val lastSyncTime = DateTime(HexagonSettings.getLastEpisodesSyncTime(context))
        Timber.d("downloadChangedFlags: since %s", lastSyncTime)

        val showIdsToLastWatched: MutableMap<Long, ShowLastWatchedInfo> = HashMap()
        val result = HexagonSyncHelper.downloadPaginated(
            context = context,
            action = "get updated episodes",
            checkNetwork = false,
            nullResponseIsError = false,
            serviceProvider = { hexagonTools.episodesService },
            executePage = { episodesService, cursor ->
                val request = episodesService.sgEpisodes
                    .setUpdatedSince(lastSyncTime) // use default server limit
                if (!cursor.isNullOrEmpty()) {
                    request.setCursor(cursor)
                }
                request.execute()
            },
            extractItems = { it.episodes },
            extractCursor = { it.cursor },
            onPage = { episodes ->
                // Record the latest last watched time and episode ID for a show by taking the one
                // with the latest updatedAt time.
                for (episode in episodes) {
                    val showTmdbId: Int = episode.showTmdbId
                    val showId = tmdbIdsToShowIds[showTmdbId]
                        ?: continue // ignore, show not added in this library

                    val watchedFlag: Int? = episode.watchedFlag
                    if (watchedFlag != null && !EpisodeTools.isUnwatched(watchedFlag)) {
                        val lastWatchedInfo = showIdsToLastWatched[showId]
                        // episodes returned in reverse chronological order, so just get the first time
                        if (lastWatchedInfo == null && episode.updatedAt != null) {
                            val updatedAtMs = episode.updatedAt.value
                            showIdsToLastWatched[showId] = ShowLastWatchedInfo(
                                updatedAtMs, episode.seasonNumber, episode.episodeNumber
                            )
                        }
                    }
                }

                buildAndApplyEpisodeUpdatesFromCloud(episodes, tmdbIdsToShowIds)
                true
            }
        )
        if (!result.isSuccess) {
            return false
        }

        if (showIdsToLastWatched.isNotEmpty()) {
            // Note: it is possible that this overwrites a more recently watched episode,
            // however, the next sync should contain this episode and restore it.
            dbShowHelper.updateLastWatchedMsIfLaterAndLastWatchedEpisodeId(
                showIdsToLastWatched,
                dbEpisodeHelper
            )
        }

        HexagonSettings.setLastEpisodesSyncTime(context, currentTime)

        return true
    }

    /**
     * Downloads watched, skipped or collected episodes of this show from Hexagon and applies
     * those flags and plays to episodes in the database.
     *
     * If a [showTvdbId] is given tries to use legacy data if no data using [showTmdbId] is found.
     *
     * @return Whether the download was successful and all changes were applied to the database.
     */
    fun downloadFlags(showId: Long, showTmdbId: Int, showTvdbId: Int?): Boolean {
        Timber.d(
            "downloadFlags: for show %s (TMDB ID %s, TVDB ID %s)",
            showId,
            showTmdbId,
            showTvdbId
        )

        var result = downloadFlagsByTmdbId(showId, showTmdbId)
        if (result.noData && showTvdbId != null && showTvdbId > 0) {
            // If no data by TMDB ID, try to get legacy data by TVDB ID.
            Timber.d("downloadFlags: no data by TMDB ID, trying by TVDB ID")
            result = downloadFlagsByTvdbId(showId, showTvdbId)
            if (result.success) {
                // If had to use legacy show data, schedule episode upload (using TMDB IDs).
                dbShowHelper.setHexagonMergeNotCompleted(showId)
            }
        }

        result.lastWatchedMs?.let {
            dbShowHelper.updateLastWatchedMsIfLater(showId, it)
        }

        return result.success
    }

    data class DownloadFlagsResult(
        val success: Boolean,
        val noData: Boolean,
        val lastWatchedMs: Long?
    ) {
        companion object {
            @JvmField
            val FAILED = DownloadFlagsResult(success = false, noData = false, lastWatchedMs = null)

            @JvmField
            val NO_DATA = DownloadFlagsResult(success = true, noData = true, lastWatchedMs = null)
        }
    }

    private fun downloadFlagsByTmdbId(showId: Long, showTmdbId: Int): DownloadFlagsResult {
        var lastWatchedMs: Long? = null
        val result = HexagonSyncHelper.downloadPaginated(
            context = context,
            action = "get episodes of show",
            checkNetwork = true,
            nullResponseIsError = true,
            serviceProvider = { hexagonTools.episodesService },
            executePage = { episodesService, cursor ->
                val request = episodesService.sgEpisodes
                    .setShowTmdbId(showTmdbId) // use default server limit
                if (!cursor.isNullOrEmpty()) {
                    request.setCursor(cursor)
                }
                // If empty server should send status 200 and empty list, so no body is a failure
                request.execute()
            },
            extractItems = { it.episodes },
            extractCursor = { it.cursor },
            onPage = { episodes ->
                // Record last watched time by taking latest updatedAt of all watched/skipped episodes
                lastWatchedMs = getLatestUpdatedAt(lastWatchedMs, episodes)
                buildAndApplyEpisodeValuesFromCloud(showId, episodes)
                true
            }
        )
        return when (result) {
            PaginatedDownloadResult.FAILED -> DownloadFlagsResult.FAILED
            // If there is no data by TMDB ID at all, try again using TVDB ID.
            PaginatedDownloadResult.EMPTY_FIRST_PAGE -> DownloadFlagsResult.NO_DATA
            PaginatedDownloadResult.SUCCESS ->
                DownloadFlagsResult(success = true, noData = false, lastWatchedMs = lastWatchedMs)
        }
    }

    private fun downloadFlagsByTvdbId(showId: Long, showTvdbId: Int): DownloadFlagsResult {
        var lastWatchedMs: Long? = null
        val result = HexagonSyncHelper.downloadPaginated(
            context = context,
            action = "get episodes of show",
            checkNetwork = true,
            nullResponseIsError = true,
            serviceProvider = { hexagonTools.episodesService },
            executePage = { episodesService, cursor ->
                val request = episodesService.get()
                    .setShowTvdbId(showTvdbId) // use default server limit
                if (!cursor.isNullOrEmpty()) {
                    request.setCursor(cursor)
                }
                // If empty server should send status 200 and empty list, so no body is a failure
                request.execute()
            },
            extractItems = { it.episodes },
            extractCursor = { it.cursor },
            onPage = { legacyEpisodes ->
                val episodes = legacyEpisodes.map { it.toCloudEpisode() }
                // Record last watched time by taking latest updatedAt of all watched/skipped episodes
                lastWatchedMs = getLatestUpdatedAt(lastWatchedMs, episodes)
                buildAndApplyEpisodeValuesFromCloud(showId, episodes)
                true
            }
        )
        return if (result.isSuccess) {
            DownloadFlagsResult(success = true, noData = false, lastWatchedMs = lastWatchedMs)
        } else {
            DownloadFlagsResult.FAILED
        }
    }

    private fun Episode.toCloudEpisode(): SgCloudEpisode {
        return SgCloudEpisode()
            .setEpisodeNumber(episodeNumber)
            .setSeasonNumber(seasonNumber)
            .setWatchedFlag(watchedFlag)
            .setPlays(plays)
            .setIsInCollection(isInCollection)
            .setCreatedAt(createdAt)
            .setUpdatedAt(updatedAt)
    }

    fun buildAndApplyEpisodeUpdatesFromCloud(
        episodes: List<SgCloudEpisode>,
        tmdbIdsToShowIds: Map<Int, Long>
    ) {
        val watchedUpdate = ArrayList<SgEpisode2WatchedUpdateByNumber>()
        val collectedUpdate = ArrayList<SgEpisode2CollectedUpdateByNumber>()
        for (episode in episodes) {
            val showTmdbId: Int = episode.showTmdbId
            val showId = tmdbIdsToShowIds[showTmdbId]
                ?: continue // ignore, show not added to this library

            episode.watchedFlag
                ?.let { buildWatchedUpdate(showId, episode, it) }
                ?.let { watchedUpdate.add(it) }

            episode.isInCollection
                ?.let { buildCollectedUpdate(showId, episode, it) }
                ?.let { collectedUpdate.add(it) }
        }

        // execute database update
        dbEpisodeHelper.updateWatchedAndCollectedByNumber(watchedUpdate, collectedUpdate)
    }

    /**
     * Note: skips updating watched flag for unwatched episodes and in collection state for
     * episodes not in collection.
     */
    fun buildAndApplyEpisodeValuesFromCloud(showId: Long, episodes: List<SgCloudEpisode>) {
        val watchedUpdate = ArrayList<SgEpisode2WatchedUpdateByNumber>()
        val collectedUpdate = ArrayList<SgEpisode2CollectedUpdateByNumber>()
        for (episode in episodes) {
            // Optimization: episodes of a newly added show are all unwatched by default, no need to
            // update them as unwatched.
            episode.watchedFlag
                ?.let {
                    if (!EpisodeTools.isUnwatched(it)) {
                        buildWatchedUpdate(showId, episode, it)
                    } else null
                }
                ?.let { watchedUpdate.add(it) }

            // Optimization: episodes of a newly added show are all not in the collection by
            // default, no need to update them as not in collection.
            episode.isInCollection
                ?.let {
                    if (it) {
                        buildCollectedUpdate(showId, episode, it)
                    } else null
                }
                ?.let { collectedUpdate.add(it) }
        }

        // execute database update
        dbEpisodeHelper.updateWatchedAndCollectedByNumber(watchedUpdate, collectedUpdate)
    }

    private fun buildWatchedUpdate(
        showId: Long,
        cloudEpisode: SgCloudEpisode,
        watchedFlag: Int
    ): SgEpisode2WatchedUpdateByNumber {
        val plays = if (EpisodeTools.isWatched(watchedFlag)) {
            // Note: plays may be null for legacy data. Protect against invalid data.
            val playsOrNull: Int? = cloudEpisode.plays
            if (playsOrNull != null && playsOrNull >= 1) {
                playsOrNull
            } else {
                1
            }
        } else {
            0 // Skipped or not watched
        }

        return SgEpisode2WatchedUpdateByNumber(
            showId = showId,
            episodeNumber = cloudEpisode.episodeNumber,
            seasonNumber = cloudEpisode.seasonNumber,
            watched = watchedFlag,
            plays = plays
        )
    }

    private fun buildCollectedUpdate(
        showId: Long,
        cloudEpisode: SgCloudEpisode,
        inCollection: Boolean
    ) = SgEpisode2CollectedUpdateByNumber(
        showId = showId,
        episodeNumber = cloudEpisode.episodeNumber,
        seasonNumber = cloudEpisode.seasonNumber,
        collected = inCollection
    )

    /**
     * Get latest updatedAt value of all watched or skipped [episodes] or the given
     * [latestUpdatedAtCurrent].
     */
    fun getLatestUpdatedAt(
        latestUpdatedAtCurrent: Long?,
        episodes: List<SgCloudEpisode>
    ): Long? {
        var latestUpdatedAt = latestUpdatedAtCurrent
        for (episode in episodes) {
            val updatedAt = episode.updatedAt?.value ?: continue
            val watchedFlag = episode.watchedFlag ?: continue

            // Only check watched or skipped
            if (EpisodeTools.isUnwatched(watchedFlag)) continue

            if (latestUpdatedAt == null || latestUpdatedAt < updatedAt) {
                latestUpdatedAt = updatedAt
            }
        }
        return latestUpdatedAt
    }

    /**
     * Uploads all watched, skipped including plays or collected episodes of this show to Hexagon.
     *
     * @return Whether the upload was successful.
     */
    fun uploadFlags(showId: Long, showTmdbId: Int): Boolean {
        // query for watched, skipped or collected episodes
        val episodesForSync = dbEpisodeHelper.getEpisodesForHexagonSync(showId)
        if (episodesForSync.isEmpty()) {
            Timber.d("uploadFlags: uploading none for show %d", showId)
            return true
        } else {
            // Issues with some requests failing at Cloud due to
            // EOFException: Unexpected end of ZLIB input stream
            // Using info log to report sizes that are uploaded to determine
            // if MAX_BATCH_SIZE is actually too large.
            // https://github.com/UweTrottmann/SeriesGuide/issues/781
            Timber.i("uploadFlags: uploading %d for show %d", episodesForSync.size, showId)
        }

        // build list of episodes to upload
        val episodes = episodesForSync.map { episodeForSync ->
            SgCloudEpisode().apply {
                seasonNumber = episodeForSync.season
                episodeNumber = episodeForSync.number

                val watchedFlag = episodeForSync.watched
                if (!EpisodeTools.isUnwatched(watchedFlag)) {
                    // Skipped or watched.
                    this.watchedFlag = watchedFlag
                    plays = episodeForSync.plays
                }

                if (episodeForSync.collected) {
                    isInCollection = true
                }
            }
        }

        return HexagonSyncHelper.uploadInBatches(
            items = episodes,
            maxBatchSize = MAX_BATCH_SIZE,
            action = "save episodes of show",
            serviceProvider = { hexagonTools.episodesService },
            uploadChunk = { episodesService, chunk ->
                val episodeList = SgCloudEpisodeList()
                episodeList.episodes = chunk
                episodeList.showTmdbId = showTmdbId
                episodesService.saveSgEpisodes(episodeList).execute()
            }
        )
    }

    companion object {
        // See API documentation on list size limit.
        const val MAX_BATCH_SIZE: Int = 500
    }
}
