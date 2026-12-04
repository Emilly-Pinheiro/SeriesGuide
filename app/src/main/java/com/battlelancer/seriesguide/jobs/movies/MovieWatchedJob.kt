// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2019 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.jobs.movies

import com.battlelancer.seriesguide.jobs.episodes.JobAction
import com.battlelancer.seriesguide.movies.tools.MovieTools

class MovieWatchedJob(
    movieTmdbId: Int,
    isWatched: Boolean,
    currentPlays: Int
) : MovieJob(
    action = if (isWatched) JobAction.MOVIE_WATCHED_SET else JobAction.MOVIE_WATCHED_REMOVE,
    movieTmdbId = movieTmdbId,
    list = MovieTools.Lists.WATCHED,
    isAdding = isWatched,
    plays = if (isWatched) currentPlays + 1 else 0
)
