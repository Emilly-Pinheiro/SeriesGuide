// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2016 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.util.tasks

import android.content.Context
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.provider.SeriesGuideContract
import com.uwetrottmann.seriesguide.backend.lists.Lists

/**
 * Task to delete a list and its items.
 */
class DeleteListTask(
    context: Context,
    private val listId: String
) : BaseHexagonListActionTask(context) {

    override val hexagonSuccessTextResId: Int = R.string.ack_list_removed

    override fun sendToHexagon(listsService: Lists): Int {
        // send list to be removed from hexagon
        return executeHexagonListsCall("remove list") {
            listsService.remove(listId).execute()
        }
    }

    override suspend fun doDatabaseUpdate(): Boolean {
        // Note: movies that are no longer on any custom or built-in list after this will be deleted
        // from the database during the next sync.

        // delete all items of the list before list to avoid violating foreign key constraints
        context.contentResolver
            .delete(
                SeriesGuideContract.ListItems.CONTENT_URI,
                SeriesGuideContract.ListItems.SELECTION_LIST,
                arrayOf(listId)
            )
        // count of deleted items is not returned, so do not check

        // delete the list
        val deleted = context.contentResolver
            .delete(SeriesGuideContract.Lists.buildListUri(listId), null, null)
        return deleted != 0
    }

}
