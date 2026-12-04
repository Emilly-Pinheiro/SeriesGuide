// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2016 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.util.tasks

import android.content.ContentValues
import android.content.Context
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.provider.SeriesGuideContract
import com.uwetrottmann.seriesguide.backend.lists.Lists

/**
 * Task to rename a list.
 */
class RenameListTask(
    context: Context,
    private val listId: String,
    private val listName: String
) : BaseHexagonListActionTask(context) {

    override val hexagonSuccessTextResId: Int = R.string.ack_list_renamed

    override fun sendToHexagon(listsService: Lists): Int {
        val wrapper = buildNamedListWrapper(listId, listName)
        return executeHexagonListsCall("rename list") {
            listsService.save(wrapper).execute()
        }
    }

    override suspend fun doDatabaseUpdate(): Boolean {
        val values = ContentValues()
        values.put(SeriesGuideContract.Lists.NAME, listName)
        val updated = context.contentResolver
            .update(SeriesGuideContract.Lists.buildListUri(listId), values, null, null)
        return updated != 0
    }
}
