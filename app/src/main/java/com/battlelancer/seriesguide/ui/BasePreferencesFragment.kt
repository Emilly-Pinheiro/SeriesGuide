// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2014 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.updatePadding
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import com.battlelancer.seriesguide.R
import com.battlelancer.seriesguide.util.ThemeUtils

/**
 * A [PreferenceFragmentCompat] which has a helper method to easily display the current settings
 * value of a [ListPreference]. Also configures the RecyclerView displaying the settings to adjust
 * bottom padding for the navigation bar.
 */
abstract class BasePreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreateRecyclerView(
        inflater: LayoutInflater,
        parent: ViewGroup,
        savedInstanceState: Bundle?
    ): RecyclerView {
        val recyclerView = super.onCreateRecyclerView(inflater, parent, savedInstanceState)
        // Add bottom padding to make it obvious where the list ends and to avoid accidental taps
        // on the navigation bar.
        val bottomPadding = resources.getDimensionPixelSize(R.dimen.large_padding)
        recyclerView.updatePadding(bottom = bottomPadding)
        // Adjust preferences RecyclerView bottom padding to navigation bar height.
        ThemeUtils.applyBottomPaddingForNavigationBar(recyclerView)
        return recyclerView
    }

    /**
     * Updates this [ListPreference]'s summary to display the entry corresponding to [value],
     * escaping `%` characters so [androidx.preference.Preference.getSummary] does not treat them
     * as format specifiers.
     */
    protected fun ListPreference.updateSummaryFromValue(
        value: String? = this.value,
        fallback: CharSequence? = null
    ) {
        val index = if (value != null) findIndexOfValue(value) else -1
        summary = if (index >= 0) {
            entries[index].toString().replace("%", "%%")
        } else {
            fallback
        }
    }
}
