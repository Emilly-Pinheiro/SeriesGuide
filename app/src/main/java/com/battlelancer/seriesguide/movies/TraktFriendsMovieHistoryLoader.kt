// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2015-2024 Uwe Trottmann

package com.battlelancer.seriesguide.movies

import android.content.Context
import com.battlelancer.seriesguide.history.BaseTraktFriendsHistoryLoader
import com.battlelancer.seriesguide.shows.history.ShowsHistoryAdapter.Item
import com.uwetrottmann.trakt5.entities.HistoryEntry
import com.uwetrottmann.trakt5.entities.User
import com.uwetrottmann.trakt5.enums.HistoryType

/**
 * Loads Trakt friends, then returns the most recently watched movie for each friend.
 */
internal class TraktFriendsMovieHistoryLoader(context: Context) :
    BaseTraktFriendsHistoryLoader(
        context = context,
        historyType = HistoryType.MOVIES,
        historyAction = "get friend movie history"
    ) {

    override fun mapHistoryEntry(user: User, entry: HistoryEntry): Item? {
        val watchedAt = entry.watched_at
        val movie = entry.movie
        if (watchedAt == null || movie == null) {
            // missing required values
            return null
        }

        val avatar = user.images?.avatar?.full
        // Poster resolved on demand, see view holder binding.
        return Item().displayData(
            watchedAt.toInstant().toEpochMilli(),
            movie.title,
            null,
            null
        )
            .tmdbId(movie.ids?.tmdb)
            .friend(user.username, avatar, entry.action)
    }
}