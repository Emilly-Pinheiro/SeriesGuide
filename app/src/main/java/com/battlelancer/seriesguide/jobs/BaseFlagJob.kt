// Copyright 2023 Uwe Trottmann
// SPDX-License-Identifier: GPL-3.0-or-later

package com.battlelancer.seriesguide.jobs

import android.content.ContentValues
import android.content.Context
import com.battlelancer.seriesguide.jobs.episodes.JobAction
import com.battlelancer.seriesguide.provider.SeriesGuideContract

abstract class BaseFlagJob(protected val action: JobAction) : FlagJob {

    /**
     * Template method defining the local flag update lifecycle: prepare data, serialize the
     * network job before mutating local state, apply database changes, persist the network job,
     * and run post-change hooks.
     */
    final override suspend fun applyLocalChanges(
        context: Context,
        requiresNetworkJob: Boolean
    ): Boolean {
        if (!prepareData(context)) {
            return false
        }

        // prepare network job
        var networkJobInfo: ByteArray? = null
        if (requiresNetworkJob) {
            networkJobInfo = prepareNetworkJob(context)
            if (networkJobInfo == null) {
                return false
            }
        }

        // apply local updates
        if (!applyDatabaseChanges(context)) {
            return false
        }

        // persist network job after successful local updates
        if (requiresNetworkJob) {
            if (!persistNetworkJob(context, networkJobInfo!!)) {
                return false
            }
        }

        onAfterLocalChanges(context)

        return true
    }

    protected open suspend fun prepareData(context: Context): Boolean = true

    protected abstract fun prepareNetworkJob(context: Context): ByteArray?

    protected abstract suspend fun applyDatabaseChanges(context: Context): Boolean

    protected open fun onAfterLocalChanges(context: Context) {}

    protected fun persistNetworkJob(context: Context, jobInfo: ByteArray): Boolean {
        val values = ContentValues()
        values.put(SeriesGuideContract.Jobs.TYPE, action.id)
        values.put(SeriesGuideContract.Jobs.CREATED_MS, System.currentTimeMillis())
        values.put(SeriesGuideContract.Jobs.EXTRAS, jobInfo)

        val insert = context.contentResolver.insert(SeriesGuideContract.Jobs.CONTENT_URI, values)

        return insert != null
    }

}