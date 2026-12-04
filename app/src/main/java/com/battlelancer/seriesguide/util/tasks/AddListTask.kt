// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2016 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.util.tasks

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import androidx.annotation.VisibleForTesting
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.lists.ListsTools
import com.battlelancer.seriesguide.provider.SeriesGuideContract
import com.uwetrottmann.seriesguide.backend.lists.Lists

/**
 * Task to add a new list.
 */
class AddListTask(
    context: Context,
    private val listName: String
) : BaseHexagonListActionTask(context) {

    @get:VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    val listId: String? = ListsTools.generateListId(listName)

    override val hexagonSuccessTextResId: Int = R.string.ack_list_added

    override fun prepareAction(): Boolean {
        // The user interface should protect against passing an empty name, but check regardless
        return listId != null
    }

    override fun sendToHexagon(listsService: Lists): Int {
        val wrapper = buildNamedListWrapper(listId!!, listName)
        return executeHexagonListsCall("add list") {
            listsService.save(wrapper).execute()
        }
    }

    override suspend fun doDatabaseUpdate(): Boolean {
        return doDatabaseUpdate(context.contentResolver, listId!!)
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    fun doDatabaseUpdate(contentResolver: ContentResolver, listId: String): Boolean {
        val values = ContentValues()
        values.put(SeriesGuideContract.Lists.LIST_ID, listId)
        values.put(SeriesGuideContract.Lists.NAME, listName)
        // default value
        values.put(SeriesGuideContract.Lists.ORDER, 0)
        contentResolver.insert(SeriesGuideContract.Lists.CONTENT_URI, values)
        return true
    }

}
