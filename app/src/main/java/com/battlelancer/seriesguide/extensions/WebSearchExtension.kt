// Copyright 2023 Uwe Trottmann
// SPDX-License-Identifier: GPL-3.0-or-later

package com.battlelancer.seriesguide.extensions

import android.content.Intent
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.util.ServiceUtils

/**
 * Performs a web search for a given episode or movie title using a search [Intent].
 */
class WebSearchExtension : BaseSearchExtension("WebSearchExtension", R.string.web_search) {

    override fun buildSearchIntent(searchTerm: String): Intent =
        ServiceUtils.buildWebSearchIntent(searchTerm)
}