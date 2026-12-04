// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2014-2024 Uwe Trottmann

package com.battlelancer.seriesguide.history

import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.loader.content.Loader
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.shows.episodes.EpisodesActivity
import com.battlelancer.seriesguide.shows.search.discover.AddShowDialogFragment
import com.battlelancer.seriesguide.util.startActivityWithAnimation
import com.uwetrottmann.trakt5.entities.HistoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Displays the latest Trakt episode watch history of the user.
 */
class UserEpisodeStreamFragment : StreamFragment() {

    override val loaderId: Int = HistoryActivity.EPISODES_LOADER_ID

    override fun createAdapter(): BaseHistoryAdapter =
        EpisodeHistoryAdapter(requireContext(), itemClickListener)

    override fun createHistoryLoader(): Loader<TraktEpisodeHistoryLoader.Result> =
        TraktEpisodeHistoryLoader(requireContext())

    private val itemClickListener: BaseHistoryAdapter.OnItemClickListener =
        object : BaseHistoryAdapter.OnItemClickListener {
            override fun onItemClick(view: View, item: HistoryEntry) {
                val season = item.episode?.season
                val number = item.episode?.number
                val showTmdbId = item.show?.ids?.tmdb
                if (season == null || number == null || showTmdbId == null) {
                    // no episode or show? give up
                    return
                }

                viewLifecycleOwner.lifecycleScope.launch {
                    val episodeIdOrNull = withContext(Dispatchers.IO) {
                        val database = SgRoomDatabase.getInstance(requireContext())
                        val showId = database.sgShow2Helper().getShowIdByTmdbId(showTmdbId)
                        if (showId != 0L) {
                            val episodeId = database.sgEpisode2Helper()
                                .getEpisodeIdByNumber(showId, season, number)
                            if (episodeId != 0L) {
                                return@withContext episodeId
                            }
                        }
                        null
                    }
                    if (episodeIdOrNull != null) {
                        // Is in database, show details.
                        val intent =
                            EpisodesActivity.intentEpisode(episodeIdOrNull, requireContext())
                        requireActivity().startActivityWithAnimation(intent, view)
                    } else {
                        // Offer to add the show if not in database.
                        AddShowDialogFragment.show(
                            requireContext(),
                            parentFragmentManager,
                            showTmdbId
                        )
                    }
                }
            }
        }
}