// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2014-2024 Uwe Trottmann

package com.battlelancer.seriesguide.history

import android.view.View
import androidx.loader.content.Loader
import com.battlelancer.seriesguide.movies.details.MovieDetailsActivity
import com.battlelancer.seriesguide.util.startActivityWithAnimation
import com.uwetrottmann.trakt5.entities.HistoryEntry

/**
 * Displays a stream of movies the user has recently watched on Trakt.
 */
class UserMovieStreamFragment : StreamFragment() {

    override val loaderId: Int = HistoryActivity.MOVIES_LOADER_ID

    override fun createAdapter(): BaseHistoryAdapter =
        MovieHistoryAdapter(requireContext(), itemClickListener)

    override fun createHistoryLoader(): Loader<TraktEpisodeHistoryLoader.Result> =
        TraktMovieHistoryLoader(requireContext())

    private val itemClickListener = object : BaseHistoryAdapter.OnItemClickListener {
        override fun onItemClick(view: View, item: HistoryEntry) {
            // display movie details
            val tmdb = item.movie?.ids?.tmdb ?: return
            val i = MovieDetailsActivity.intentMovie(requireContext(), tmdb)
            requireContext().startActivityWithAnimation(i, view)
        }
    }
}