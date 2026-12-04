// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2026 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.history

import android.content.Context
import android.text.TextUtils
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.SgApp
import com.battlelancer.seriesguide.shows.history.ShowsHistoryAdapter.Item
import com.battlelancer.seriesguide.traktapi.SgTrakt
import com.battlelancer.seriesguide.traktapi.TraktCredentials
import com.uwetrottmann.androidutils.GenericSimpleLoader
import com.uwetrottmann.trakt5.entities.HistoryEntry
import com.uwetrottmann.trakt5.entities.User
import com.uwetrottmann.trakt5.entities.UserSlug
import com.uwetrottmann.trakt5.enums.Extended
import com.uwetrottmann.trakt5.enums.HistoryType

/**
 * Base template loader that fetches Trakt friends, retrieves the most recent [historyType] entry
 * for each friend, maps it via [mapHistoryEntry], sorts entries newest-first, and prepends the
 * "Friends recently" header.
 */
internal abstract class BaseTraktFriendsHistoryLoader(
    context: Context,
    private val historyType: HistoryType,
    private val historyAction: String
) : GenericSimpleLoader<List<Item>?>(context) {

    final override fun loadInBackground(): List<Item>? {
        if (!TraktCredentials.get(context).hasCredentials()) {
            return null
        }

        // get all trakt friends
        val traktUsers = SgApp.getServicesComponent(context).trakt().users()
        val friends = SgTrakt.executeAuthenticatedCall(
            context,
            traktUsers.friends(UserSlug.ME, Extended.FULL),
            "get friends"
        ) ?: return null

        if (friends.isEmpty()) {
            return null // no friends, done.
        }

        onBeforeMapping()

        val entries = mutableListOf<Item>()
        for (friend in friends) {
            // at least need a userSlug
            val user = friend.user ?: continue
            val userSlug = user.ids?.slug
            if (TextUtils.isEmpty(userSlug)) {
                continue
            }

            // get last watched item
            val history = SgTrakt.executeCall(
                traktUsers.history(
                    UserSlug(userSlug), historyType, 1, 1,
                    null, null, null
                ),
                historyAction
            )
            if (history.isNullOrEmpty()) {
                continue // no history
            }

            mapHistoryEntry(user, history[0])?.let { entries.add(it) }
        }

        return if (entries.isEmpty()) {
            emptyList()
        } else {
            // estimate list size
            val items: MutableList<Item> = ArrayList(entries.size + 1)
            // add header
            items.add(
                Item().header(context.getString(R.string.friends_recently), true)
            )
            // add latest first
            entries.sortByDescending { it.timestamp }
            items.addAll(entries)
            items
        }
    }

    /**
     * Optional hook invoked once before mapping friend history entries.
     */
    protected open fun onBeforeMapping() {}

    protected abstract fun mapHistoryEntry(user: User, entry: HistoryEntry): Item?
}
