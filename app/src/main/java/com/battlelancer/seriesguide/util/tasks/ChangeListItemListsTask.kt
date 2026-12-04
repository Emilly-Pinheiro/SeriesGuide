// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2016 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.util.tasks

import android.content.ContentProviderOperation
import android.content.Context
import android.content.OperationApplicationException
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.SgApp
import com.battlelancer.seriesguide.provider.SeriesGuideContract
import com.battlelancer.seriesguide.provider.SeriesGuideContract.ListItemTypes
import com.battlelancer.seriesguide.provider.SeriesGuideContract.ListItems
import com.battlelancer.seriesguide.util.DBUtils
import com.uwetrottmann.seriesguide.backend.lists.Lists
import timber.log.Timber

/**
 * Task to add or remove an item to and from lists.
 *
 * If the [itemType] is a movie, also adds to or deletes it from the database depending on if it
 * is on a custom list or built-in list after the list changes.
 */
class ChangeListItemListsTask(
    context: Context,
    private val itemTmdbId: Int,
    @ListItemTypes private val itemType: Int,
    private val addToTheseLists: List<String>,
    private val removeFromTheseLists: List<String>
) : BaseHexagonListActionTask(context) {

    override val hexagonSuccessTextResId: Int = R.string.ack_list_item_manage

    override fun sendToHexagon(listsService: Lists): Int {
        if (addToTheseLists.isNotEmpty()) {
            val wrapper = buildListItemsWrapper(
                addToTheseLists.map { listId ->
                    listId to ListItems.generateListItemId(itemTmdbId, itemType, listId)
                }
            )
            val result = executeHexagonListsCall("add list items") {
                listsService.save(wrapper).execute()
            }
            if (result != SUCCESS) return result
        }

        if (removeFromTheseLists.isNotEmpty()) {
            val wrapper = buildListItemsWrapper(
                removeFromTheseLists.map { listId ->
                    listId to ListItems.generateListItemId(itemTmdbId, itemType, listId)
                }
            )
            val result = executeHexagonListsCall("remove list items") {
                listsService.removeItems(wrapper).execute()
            }
            if (result != SUCCESS) return result
        }

        return SUCCESS
    }

    override suspend fun doDatabaseUpdate(): Boolean {
        val batch = ArrayList<ContentProviderOperation>(
            addToTheseLists.size + removeFromTheseLists.size
        )
        for (listId in addToTheseLists) {
            val listItemId = ListItems.generateListItemId(itemTmdbId, itemType, listId)

            batch.add(
                ContentProviderOperation
                    .newInsert(ListItems.CONTENT_URI)
                    .withValue(ListItems.LIST_ITEM_ID, listItemId)
                    .withValue(ListItems.ITEM_REF_ID, itemTmdbId)
                    .withValue(ListItems.TYPE, itemType)
                    .withValue(SeriesGuideContract.Lists.LIST_ID, listId)
                    .build()
            )
        }
        for (listId in removeFromTheseLists) {
            val listItemId = ListItems.generateListItemId(itemTmdbId, itemType, listId)
            batch.add(
                ContentProviderOperation
                    .newDelete(ListItems.buildListItemUri(listItemId))
                    .build()
            )
        }

        // apply ops
        try {
            DBUtils.applyInSmallBatches(context, batch)
        } catch (e: OperationApplicationException) {
            Timber.e(e, "Applying list changes failed")
            return false
        }

        // For a movie, also add it to or delete it from the database depending on if it is on
        // any custom lists or built-in lists after the above list changes.
        if (itemType == ListItemTypes.TMDB_MOVIE) {
            val success = SgApp.getServicesComponent(context).movieTools()
                .addToOrDeleteFromDatabaseAfterCustomListChange(itemTmdbId)
            if (!success) {
                return false
            }
        }

        return true
    }
}
