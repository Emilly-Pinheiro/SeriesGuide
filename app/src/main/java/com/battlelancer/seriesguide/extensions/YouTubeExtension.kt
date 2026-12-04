// Copyright 2023 Uwe Trottmann
// SPDX-License-Identifier: GPL-3.0-or-later

package com.battlelancer.seriesguide.extensions

import android.content.Intent
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.util.ServiceUtils

/**
 * Searches YouTube for an episode or movie title. Useful for web shows and trailers!
 */
class YouTubeExtension : BaseSearchExtension("YouTubeExtension", R.string.extension_youtube) {

    override fun buildSearchIntent(searchTerm: String): Intent =
        ServiceUtils.buildYouTubeSearchIntent(searchTerm)
}