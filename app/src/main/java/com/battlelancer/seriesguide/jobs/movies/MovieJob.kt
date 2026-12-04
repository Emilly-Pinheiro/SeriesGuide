// Copyright 2023 Uwe Trottmann
// SPDX-License-Identifier: GPL-3.0-or-later

package com.battlelancer.seriesguide.jobs.movies

import android.content.Context
import com.battlelancer.seriesguide.SgApp
import com.battlelancer.seriesguide.jobs.BaseFlagJob
import com.battlelancer.seriesguide.jobs.SgJobInfo
import com.battlelancer.seriesguide.jobs.episodes.JobAction
import com.battlelancer.seriesguide.movies.details.MovieDetailsFragment.MovieChangedEvent
import com.battlelancer.seriesguide.movies.tools.MovieTools
import com.google.flatbuffers.FlatBufferBuilder
import org.greenrobot.eventbus.EventBus

open class MovieJob(
    action: JobAction,
    private val movieTmdbId: Int,
    private val list: MovieTools.Lists,
    private val isAdding: Boolean,
    private val plays: Int = 0
) : BaseFlagJob(action) {

    override fun supportsHexagon(): Boolean {
        return true
    }

    override fun supportsTrakt(): Boolean {
        return true
    }

    override fun prepareNetworkJob(context: Context): ByteArray? {
        val builder = FlatBufferBuilder(0)

        val jobInfo = SgJobInfo.createSgJobInfo(builder, 0, 0, movieTmdbId, plays, 0)

        builder.finish(jobInfo)
        return builder.sizedByteArray()
    }

    override suspend fun applyDatabaseChanges(context: Context): Boolean {
        val movieTools = SgApp.getServicesComponent(context).movieTools()
        return if (isAdding) {
            movieTools.addToList(movieTmdbId, list)
        } else {
            movieTools.removeFromList(movieTmdbId, list)
        }
    }

    override fun onAfterLocalChanges(context: Context) {
        // post event to update button states
        EventBus.getDefault().post(MovieChangedEvent(movieTmdbId))
    }
}