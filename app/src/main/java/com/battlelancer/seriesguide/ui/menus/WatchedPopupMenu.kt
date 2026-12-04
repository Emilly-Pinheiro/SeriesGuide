// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2026 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.ui.menus

import android.content.Context
import android.view.View
import androidx.appcompat.widget.PopupMenu
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.billing.BillingTools

/**
 * Displays the watched item popup menu ("Watch again" gated on supporter access, or "Set not
 * watched").
 */
object WatchedPopupMenu {

    fun show(
        anchor: View,
        context: Context = anchor.context,
        onWatchAgain: () -> Unit,
        onSetNotWatched: () -> Unit
    ) {
        PopupMenu(anchor.context, anchor).apply {
            inflate(R.menu.watched_popup_menu)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.watched_popup_menu_watch_again -> {
                        // Multiple plays are for supporters only.
                        if (BillingTools.hasAccessToPaidFeatures()) {
                            onWatchAgain()
                        } else {
                            BillingTools.advertiseSubscription(context)
                        }
                        true
                    }
                    R.id.watched_popup_menu_set_not_watched -> {
                        onSetNotWatched()
                        true
                    }
                    else -> false
                }
            }
        }.show()
    }
}
