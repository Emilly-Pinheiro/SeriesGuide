// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2026 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.extensions

import android.content.Intent
import androidx.annotation.StringRes
import com.battlelancer.seriesguide.api.Action
import com.battlelancer.seriesguide.api.Episode
import com.battlelancer.seriesguide.api.Movie
import com.battlelancer.seriesguide.api.SeriesGuideExtension

/**
 * Base template for built-in search extensions that publish a view-intent search action for an
 * episode (`"<showTitle> <episodeTitle>"`) or movie (`"<movieTitle>"`).
 */
abstract class BaseSearchExtension(
    name: String,
    @StringRes private val actionTitleRes: Int
) : SeriesGuideExtension(name) {

    final override fun onRequest(episodeIdentifier: Int, episode: Episode) {
        // we need at least a show and an episode title
        if (episode.showTitle.isNullOrEmpty() || episode.title.isNullOrEmpty()) {
            return
        }
        publishSearchAction(
            episodeIdentifier,
            String.format("%s %s", episode.showTitle, episode.title)
        )
    }

    final override fun onRequest(movieIdentifier: Int, movie: Movie) {
        // we need at least a movie title
        if (movie.title.isNullOrEmpty()) {
            return
        }
        publishSearchAction(movieIdentifier, movie.title)
    }

    protected abstract fun buildSearchIntent(searchTerm: String): Intent

    private fun publishSearchAction(identifier: Int, searchTerm: String) {
        publishAction(
            Action.Builder(getString(actionTitleRes), identifier)
                .viewIntent(buildSearchIntent(searchTerm))
                .build()
        )
    }
}
