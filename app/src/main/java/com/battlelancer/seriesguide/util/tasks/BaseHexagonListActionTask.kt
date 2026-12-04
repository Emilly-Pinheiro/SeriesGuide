// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2026 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.util.tasks

import android.content.Context
import androidx.annotation.StringRes
import com.battlelancer.seriesguide.SgApp
import com.battlelancer.seriesguide.util.Errors
import com.uwetrottmann.seriesguide.backend.lists.Lists
import com.uwetrottmann.seriesguide.backend.lists.model.SgList
import com.uwetrottmann.seriesguide.backend.lists.model.SgListItem
import com.uwetrottmann.seriesguide.backend.lists.model.SgListList
import java.io.IOException

/**
 * Base template for list action tasks that sync with Hexagon (never Trakt) and then update the
 * local database.
 */
abstract class BaseHexagonListActionTask(context: Context) : BaseActionTask(context) {

    final override val isSendingToTrakt: Boolean = false

    @get:StringRes
    protected abstract val hexagonSuccessTextResId: Int

    final override val successTextResId: Int
        get() = if (isSendingToHexagon) hexagonSuccessTextResId else 0

    final override suspend fun doBackgroundAction(): Int {
        if (!prepareAction()) {
            return ERROR_DATABASE
        }

        if (isSendingToHexagon) {
            val hexagonTools = SgApp.getServicesComponent(context).hexagonTools()
            val listsService = hexagonTools.listsService
                ?: return ERROR_HEXAGON_API // no longer signed in

            val hexagonResult = sendToHexagon(listsService)
            if (hexagonResult != SUCCESS) {
                return hexagonResult
            }
        }

        if (!doDatabaseUpdate()) {
            return ERROR_DATABASE
        }

        return SUCCESS
    }

    /**
     * Optional validation/preparation hook executed before calling Hexagon or updating the database.
     */
    protected open fun prepareAction(): Boolean = true

    protected abstract fun sendToHexagon(listsService: Lists): Int

    protected abstract suspend fun doDatabaseUpdate(): Boolean

    protected inline fun executeHexagonListsCall(action: String, call: () -> Unit): Int {
        return try {
            call()
            SUCCESS
        } catch (e: IOException) {
            Errors.logAndReportHexagon(action, e)
            ERROR_HEXAGON_API
        }
    }

    protected fun buildNamedListWrapper(listId: String, listName: String): SgListList {
        val list = SgList().apply {
            this.listId = listId
            this.name = listName
        }
        return SgListList().apply {
            lists = listOf(list)
        }
    }

    protected fun buildListItemsWrapper(listIdToItemId: List<Pair<String, String>>): SgListList {
        val lists = listIdToItemId.map { (listId, listItemId) ->
            SgList().apply {
                this.listId = listId
                listItems = listOf(
                    SgListItem().apply {
                        this.listItemId = listItemId
                    }
                )
            }
        }
        return SgListList().apply {
            this.lists = lists
        }
    }
}
