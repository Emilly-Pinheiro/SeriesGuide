// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2016 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.util.tasks

import android.content.Context
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.provider.SeriesGuideContract.ListItems
import com.uwetrottmann.seriesguide.backend.lists.Lists

/**
 * Task to remove an item from a single list (basically delete the list item).
 *
 * Note: does not delete a movie from the database if it is no longer on a custom (or built-in) list
 * afterward, this is done during the next sync.
 */
class RemoveListItemTask(
    context: Context,
    private val listItemId: String
) : BaseHexagonListActionTask(context) {

    override val hexagonSuccessTextResId: Int = R.string.ack_list_item_removed

    override fun sendToHexagon(listsService: Lists): Int {
        // extract the list id of this list item
        val splitListItemId = ListItems.splitListItemId(listItemId)
            ?: return ERROR_DATABASE
        val removeFromListId = splitListItemId[2]

        // send the item to be removed from hexagon
        val wrapper = buildListItemsWrapper(listOf(removeFromListId to listItemId))
        return executeHexagonListsCall("remove list item") {
            listsService.removeItems(wrapper).execute()
        }
    }

    override suspend fun doDatabaseUpdate(): Boolean {
        val deleted = context.contentResolver
            .delete(ListItems.buildListItemUri(listItemId), null, null)
        return deleted != 0 // if 0 nothing got deleted
    }

}
