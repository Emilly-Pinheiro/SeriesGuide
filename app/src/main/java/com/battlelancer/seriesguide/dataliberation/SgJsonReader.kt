// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2026 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.dataliberation

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.stream.JsonReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Streams items one by one from a JSON array in [inputStream], closing the stream when finished.
 * Counterpart to [SgJsonWriter].
 */
class SgJsonReader<T>(
    private val itemClass: Class<T>,
    private val inputStream: InputStream
) {

    @Throws(JsonParseException::class, IOException::class, IllegalArgumentException::class)
    fun read(onItem: (T) -> Unit) {
        val gson = Gson()
        JsonReader(InputStreamReader(inputStream, "UTF-8")).use { reader ->
            reader.beginArray()
            while (reader.hasNext()) {
                val item = gson.fromJson<T>(reader, itemClass)
                onItem(item)
            }
            reader.endArray()
        }
    }
}
