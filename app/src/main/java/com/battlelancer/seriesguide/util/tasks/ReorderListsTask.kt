// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2016 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.util.tasks

import android.content.ContentProviderOperation
import android.content.Context
import android.content.OperationApplicationException
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.provider.SeriesGuideContract
import com.battlelancer.seriesguide.util.DBUtils
import com.uwetrottmann.seriesguide.backend.lists.Lists
import com.uwetrottmann.seriesguide.backend.lists.model.SgList
import com.uwetrottmann.seriesguide.backend.lists.model.SgListList
import timber.log.Timber

/**
 * Task to reorder all lists.
 *
 * The given lists order number will be changed to their position in the given list.
 */
class ReorderListsTask(
    context: Context,
    private val listIdsInOrder: List<String>
) : BaseHexagonListActionTask(context) {

    override val hexagonSuccessTextResId: Int = R.string.ack_lists_reordered

    override fun sendToHexagon(listsService: Lists): Int {
        // send lists with updated order to hexagon
        val wrapper = SgListList().apply {
            lists = buildListsList(listIdsInOrder)
        }
        return executeHexagonListsCall("reorder lists") {
            listsService.save(wrapper).execute()
        }
    }

    private fun buildListsList(listsToChange: List<String>): List<SgList> {
        val lists: MutableList<SgList> = ArrayList(listsToChange.size)
        for (position in listsToChange.indices) {
            val listId = listsToChange[position]
            val list = SgList()
            list.listId = listId
            list.order = position
            lists.add(list)
        }
        return lists
    }

    override suspend fun doDatabaseUpdate(): Boolean {
        val batch = ArrayList<ContentProviderOperation>()
        for (position in listIdsInOrder.indices) {
            val listId = listIdsInOrder[position]
            batch.add(
                ContentProviderOperation.newUpdate(
                    SeriesGuideContract.Lists.buildListUri(listId)
                )
                    .withValue(SeriesGuideContract.Lists.ORDER, position)
                    .build()
            )
        }

        try {
            DBUtils.applyInSmallBatches(context, batch)
        } catch (e: OperationApplicationException) {
            Timber.e(e, "doDatabaseUpdate: failed to save reordered lists.")
            return false
        }
        return true
    }
}
