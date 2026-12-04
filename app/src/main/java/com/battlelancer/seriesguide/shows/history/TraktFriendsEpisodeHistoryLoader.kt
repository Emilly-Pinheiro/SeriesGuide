// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2015-2024 Uwe Trottmann

package com.battlelancer.seriesguide.shows.history

import android.content.Context
import androidx.collection.SparseArrayCompat
import com.battlelancer.seriesguide.SgApp.Companion.getServicesComponent
import com.battlelancer.seriesguide.history.BaseTraktFriendsHistoryLoader
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.settings.DisplaySettings
import com.battlelancer.seriesguide.shows.database.SgEpisode2Helper
import com.battlelancer.seriesguide.shows.history.ShowsHistoryAdapter.Item
import com.battlelancer.seriesguide.util.ImageTools
import com.battlelancer.seriesguide.util.LanguageTools
import com.battlelancer.seriesguide.util.TextTools
import com.uwetrottmann.trakt5.entities.HistoryEntry
import com.uwetrottmann.trakt5.entities.User
import com.uwetrottmann.trakt5.enums.HistoryType

/**
 * Loads Trakt friends, then returns the most recently watched episode for each friend.
 */
internal class TraktFriendsEpisodeHistoryLoader(context: Context) :
    BaseTraktFriendsHistoryLoader(
        context = context,
        historyType = HistoryType.EPISODES,
        historyAction = "get friend episode history"
    ) {

    private lateinit var tmdbIdsToPoster: SparseArrayCompat<String>
    private lateinit var episodeHelper: SgEpisode2Helper
    private var hideTitle: Boolean = false

    override fun onBeforeMapping() {
        tmdbIdsToPoster = getServicesComponent(context).showTools().getTmdbIdsToPoster()
        episodeHelper = SgRoomDatabase.getInstance(context).sgEpisode2Helper()
        hideTitle = DisplaySettings.preventSpoilers(context)
    }

    override fun mapHistoryEntry(user: User, entry: HistoryEntry): Item? {
        val watchedAt = entry.watched_at
        val episode = entry.episode
        val season = episode?.season
        val number = episode?.number
        val show = entry.show
        if (watchedAt == null
            || episode == null || season == null || number == null
            || show == null) {
            // missing required values
            return null
        }

        // look for a poster
        val showTmdbId = show.ids?.tmdb
        val posterUrl: String? = if (showTmdbId != null) {
            // prefer poster of already added show, fall back to first uploaded poster
            ImageTools.posterUrlOrResolve(
                tmdbIdsToPoster[showTmdbId],
                showTmdbId, LanguageTools.LANGUAGE_EN, context
            )
        } else {
            null
        }

        val avatar = user.images?.avatar?.full
        val episodeString = TextTools.getNextEpisodeString(
            context,
            season, number,
            if (hideTitle) null else episode.title
        )

        val episodeTmdbIdOrNull = episode.ids?.tmdb
        val localEpisodeIdOrZero = if (episodeTmdbIdOrNull != null) {
            episodeHelper.getEpisodeIdByTmdbId(episodeTmdbIdOrNull)
        } else 0

        return Item()
            .displayData(
                watchedAt.toInstant().toEpochMilli(),
                show.title,
                episodeString,
                posterUrl
            )
            .episodeIds(localEpisodeIdOrZero, showTmdbId ?: 0)
            .friend(user.username, avatar, entry.action)
    }
}