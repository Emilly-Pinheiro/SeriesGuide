// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2020 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.jobs.movies

import com.battlelancer.seriesguide.jobs.episodes.JobAction
import com.battlelancer.seriesguide.movies.tools.MovieTools

/**
 * Adds or removes a movie from the watchlist.
 */
class MovieWatchlistJob(
    movieTmdbId: Int,
    isInWatchlist: Boolean
) : MovieJob(
    action = if (isInWatchlist) JobAction.MOVIE_WATCHLIST_ADD else JobAction.MOVIE_WATCHLIST_REMOVE,
    movieTmdbId = movieTmdbId,
    list = MovieTools.Lists.WATCHLIST,
    isAdding = isInWatchlist
)