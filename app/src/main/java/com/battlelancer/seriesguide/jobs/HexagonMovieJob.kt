// Copyright 2023 Uwe Trottmann
// SPDX-License-Identifier: GPL-3.0-or-later

package com.battlelancer.seriesguide.jobs

import android.content.Context
import com.battlelancer.seriesguide.backend.HexagonTools
import com.battlelancer.seriesguide.jobs.episodes.JobAction
import com.battlelancer.seriesguide.jobs.episodes.JobAction.MOVIE_COLLECTION_ADD
import com.battlelancer.seriesguide.jobs.episodes.JobAction.MOVIE_COLLECTION_REMOVE
import com.battlelancer.seriesguide.jobs.episodes.JobAction.MOVIE_WATCHED_REMOVE
import com.battlelancer.seriesguide.jobs.episodes.JobAction.MOVIE_WATCHED_SET
import com.battlelancer.seriesguide.jobs.episodes.JobAction.MOVIE_WATCHLIST_ADD
import com.battlelancer.seriesguide.jobs.episodes.JobAction.MOVIE_WATCHLIST_REMOVE
import com.uwetrottmann.seriesguide.backend.movies.model.Movie
import com.uwetrottmann.seriesguide.backend.movies.model.MovieList

class HexagonMovieJob(
    private val hexagonTools: HexagonTools,
    action: JobAction,
    jobInfo: SgJobInfo
) : BaseNetworkMovieJob(action, jobInfo) {

    override fun execute(context: Context): NetworkJobResult {
        val uploadWrapper = MovieList()
        uploadWrapper.movies = getMovieForHexagon()

        val resultCode = executeHexagonCall(
            action = "save movie",
            serviceProvider = { hexagonTools.moviesService },
            call = { it.save(uploadWrapper).execute() }
        )
        return buildResult(context, resultCode)
    }

    private fun getMovieForHexagon(): List<Movie> {
        val movie = Movie()
        movie.tmdbId = jobInfo.movieTmdbId()

        when (action) {
            MOVIE_COLLECTION_ADD -> movie.isInCollection = true
            MOVIE_COLLECTION_REMOVE -> movie.isInCollection = false
            MOVIE_WATCHLIST_ADD -> movie.isInWatchlist = true
            MOVIE_WATCHLIST_REMOVE -> movie.isInWatchlist = false
            MOVIE_WATCHED_SET -> {
                movie.isWatched = true
                movie.plays = jobInfo.plays()
            }
            MOVIE_WATCHED_REMOVE -> {
                movie.isWatched = false
                movie.plays = 0
            }
            else -> throw IllegalArgumentException("Action $action not supported.")
        }

        val movies = ArrayList<Movie>()
        movies.add(movie)
        return movies
    }
}
