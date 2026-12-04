// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright © 2026 Uwe Trottmann <uwe@uwetrottmann.com>

package com.battlelancer.seriesguide.dataliberation

import android.content.Context
import com.battlelancer.seriesguide.dataliberation.JsonExportTask.Export
import com.battlelancer.seriesguide.dataliberation.JsonExportTask.ListItemTypesExport
import com.battlelancer.seriesguide.dataliberation.model.Episode
import com.battlelancer.seriesguide.dataliberation.model.ListItem
import com.battlelancer.seriesguide.dataliberation.model.Movie
import com.battlelancer.seriesguide.dataliberation.model.Season
import com.battlelancer.seriesguide.dataliberation.model.Show
import com.battlelancer.seriesguide.lists.database.SgList
import com.battlelancer.seriesguide.lists.database.SgListHelper
import com.battlelancer.seriesguide.movies.database.MovieHelper
import com.battlelancer.seriesguide.movies.database.SgMovie
import com.battlelancer.seriesguide.provider.SeriesGuideContract.ListItemTypes
import com.battlelancer.seriesguide.provider.SgRoomDatabase
import com.battlelancer.seriesguide.shows.database.SgEpisode2Helper
import com.battlelancer.seriesguide.shows.database.SgSeason2Helper
import com.battlelancer.seriesguide.shows.database.SgShow2
import com.battlelancer.seriesguide.shows.database.SgShow2Helper
import com.battlelancer.seriesguide.shows.episodes.EpisodeTools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.io.OutputStream
import com.battlelancer.seriesguide.dataliberation.model.List as ExportList

/**
 * Queries local database entities, transforms them to backup JSON models, and streams them to an
 * [OutputStream] via [SgJsonWriter]. Composed by both [JsonExportTask] and [AutoBackupTask].
 */
class JsonStreamExporter(
    private val sgShow2Helper: SgShow2Helper,
    private val sgSeason2Helper: SgSeason2Helper,
    private val sgEpisode2Helper: SgEpisode2Helper,
    private val sgListHelper: SgListHelper,
    private val movieHelper: MovieHelper
) {

    constructor(context: Context) : this(
        SgRoomDatabase.getInstance(context).sgShow2Helper(),
        SgRoomDatabase.getInstance(context).sgSeason2Helper(),
        SgRoomDatabase.getInstance(context).sgEpisode2Helper(),
        SgRoomDatabase.getInstance(context).sgListHelper(),
        SgRoomDatabase.getInstance(context).movieHelper()
    )

    @Throws(IOException::class)
    suspend fun writeJsonStream(
        coroutineScope: CoroutineScope,
        export: Export,
        isFullDump: Boolean,
        out: OutputStream,
        onProgress: suspend (total: Int, done: Int) -> Unit = { _, _ -> }
    ) {
        when (export) {
            Export.Shows -> writeJsonStreamShows(coroutineScope, isFullDump, out, onProgress)
            Export.Lists -> writeJsonStreamLists(coroutineScope, out, onProgress)
            Export.Movies -> writeJsonStreamMovies(coroutineScope, isFullDump, out, onProgress)
        }
    }

    @Throws(IOException::class)
    suspend fun writeJsonStreamShows(
        coroutineScope: CoroutineScope,
        isFullDump: Boolean,
        out: OutputStream,
        onProgress: suspend (total: Int, done: Int) -> Unit = { _, _ -> }
    ) {
        writeItems(
            coroutineScope = coroutineScope,
            items = sgShow2Helper.getShowsForExport(),
            outputClass = Show::class.java,
            out = out,
            onProgress = onProgress
        ) { sgShow -> sgShow.toExportShow(isFullDump) }
    }

    @Throws(IOException::class)
    suspend fun writeJsonStreamLists(
        coroutineScope: CoroutineScope,
        out: OutputStream,
        onProgress: suspend (total: Int, done: Int) -> Unit = { _, _ -> }
    ) {
        writeItems(
            coroutineScope = coroutineScope,
            items = sgListHelper.getListsForExport(),
            outputClass = ExportList::class.java,
            out = out,
            onProgress = onProgress
        ) { sgList -> sgList.toExportList() }
    }

    @Throws(IOException::class)
    suspend fun writeJsonStreamMovies(
        coroutineScope: CoroutineScope,
        isFullDump: Boolean,
        out: OutputStream,
        onProgress: suspend (total: Int, done: Int) -> Unit = { _, _ -> }
    ) {
        writeItems(
            coroutineScope = coroutineScope,
            items = movieHelper.getMoviesForExport(),
            outputClass = Movie::class.java,
            out = out,
            onProgress = onProgress
        ) { sgMovie -> sgMovie.toExportMovie(isFullDump) }
    }

    @Throws(IOException::class)
    private suspend fun <T, O> writeItems(
        coroutineScope: CoroutineScope,
        items: List<T>,
        outputClass: Class<O>,
        out: OutputStream,
        onProgress: suspend (total: Int, done: Int) -> Unit,
        transform: (T) -> O
    ) {
        // Last chance to stop (to avoid partially writing the file)
        coroutineScope.ensureActive()

        SgJsonWriter(
            itemsToTransform = items,
            outputClass = outputClass,
            outputStream = out,
            transform = transform
        ).write { total, done ->
            onProgress(total, done)
        }
    }

    private fun SgShow2.toExportShow(isFullDump: Boolean): Show {
        val show = Show()
        show.tmdb_id = tmdbId
        show.tvdb_id = tvdbId
        show.title = title
        show.favorite = favorite
        show.notify = notify
        show.hidden = hidden
        // Note: not mapping legacy language codes so backups can be imported in older versions,
        // which would drop the language if it isn't recognized.
        show.language = language
        show.release_time = releaseTimeOrDefault
        show.release_weekday = releaseWeekDayOrDefault
        show.release_timezone = releaseTimeZone
        show.country = releaseCountry
        // Note: do not set default values for custom time if never configured, set to null
        // instead. This avoids restoring a backup overwriting values in Cloud on next sync.
        show.custom_release_time = customReleaseTime
        show.custom_release_day_offset = customReleaseDayOffset
        show.custom_release_timezone = customReleaseTimeZone
        show.last_watched_ms = lastWatchedMs
        show.poster = poster
        show.content_rating = contentRating
        show.status = DataLiberationTools.decodeShowStatus(statusOrUnknown)
        show.runtime = runtime ?: 0
        show.network = network
        show.imdb_id = imdbId
        show.trakt_id = traktId
        show.first_aired = firstRelease
        show.rating_user = ratingUser
        // Do not export empty or blank text (blank text should never get saved, but don't
        // trust what's in the database) to keep file small and imports fast.
        show.user_note = userNote?.ifBlank { null }
        show.user_note_trakt_id = userNoteTraktId
        if (isFullDump) {
            show.overview = overview
            show.rating_tmdb = ratingTmdb
            show.rating_tmdb_votes = ratingTmdbVotes
            show.rating = ratingTrakt
            show.rating_votes = ratingTraktVotes
            show.genres = genres
        }

        show.seasons = getSeasons(id, isFullDump)
        return show
    }

    /**
     * Returns possibly empty list of seasons with episodes.
     */
    private fun getSeasons(showId: Long, isFullDump: Boolean): List<Season> {
        val list = ArrayList<Season>()

        val seasons = sgSeason2Helper.getSeasonsForExport(showId)

        for (sgSeason in seasons) {
            val season = Season()
            season.tmdb_id = sgSeason.tmdbId
            season.tvdb_id = sgSeason.tvdbId
            season.season = sgSeason.number

            season.episodes = getEpisodes(sgSeason.id, isFullDump)

            // Do not export season to JSON if it has no episodes
            if (season.episodes.isNotEmpty()) {
                list.add(season)
            }
        }
        return list
    }

    /**
     * Returns possibly empty list of episodes for season.
     */
    private fun getEpisodes(seasonId: Long, isFullDump: Boolean): List<Episode> {
        val list = ArrayList<Episode>()
        val episodes = sgEpisode2Helper.getEpisodesForExport(seasonId)

        for (episodeDb in episodes) {
            val episodeExport = Episode()
            episodeExport.tmdb_id = episodeDb.tmdbId
            episodeExport.tvdb_id = episodeDb.tvdbId
            episodeExport.episode = episodeDb.number
            episodeExport.episode_absolute = episodeDb.absoluteNumber
            episodeExport.episode_dvd = episodeDb.dvdNumber
            val episodeFlag = episodeDb.watched
            episodeExport.watched = EpisodeTools.isWatched(episodeFlag)
            episodeExport.skipped = EpisodeTools.isSkipped(episodeFlag)
            episodeExport.plays = episodeDb.playsOrZero
            episodeExport.collected = episodeDb.collected
            episodeExport.title = episodeDb.title
            episodeExport.first_aired = episodeDb.firstReleasedMs
            episodeExport.rating_user = episodeDb.ratingUser
            if (isFullDump) {
                episodeExport.overview = episodeDb.overview
                episodeExport.image = episodeDb.image
                episodeExport.writers = episodeDb.writers
                episodeExport.gueststars = episodeDb.guestStars
                episodeExport.directors = episodeDb.directors
                episodeExport.rating_tmdb = episodeDb.ratingTmdb
                episodeExport.rating_tmdb_votes = episodeDb.ratingTmdbVotes
                episodeExport.rating = episodeDb.ratingTrakt
                episodeExport.rating_votes = episodeDb.ratingTraktVotes
            }

            list.add(episodeExport)
        }
        return list
    }

    private fun SgList.toExportList(): ExportList {
        val list = ExportList()
        list.list_id = listId
        list.name = name
        list.order = orderOrDefault
        addListItems(list)
        return list
    }

    private fun addListItems(list: ExportList) {
        val listItems = sgListHelper.getListItemsForExport(list.list_id)

        list.items = ArrayList()
        for (listItem in listItems) {
            val item = ListItem()
            item.list_item_id = listItem.listItemId
            item.externalId = listItem.itemRefId
            // Note: export legacy types so users can get to legacy data if they need to.
            when (listItem.type) {
                ListItemTypes.TMDB_MOVIE -> item.type = ListItemTypesExport.MOVIE
                ListItemTypes.TVDB_SHOW -> item.type = ListItemTypesExport.SHOW
                ListItemTypes.TMDB_SHOW -> item.type = ListItemTypesExport.TMDB_SHOW
                ListItemTypes.SEASON -> item.type = ListItemTypesExport.SEASON
                ListItemTypes.EPISODE -> item.type = ListItemTypesExport.EPISODE
            }

            list.items.add(item)
        }
    }

    private fun SgMovie.toExportMovie(isFullDump: Boolean): Movie {
        val movie = Movie()
        movie.tmdb_id = tmdbId
        movie.imdb_id = imdbId
        movie.title = title
        movie.released_utc_ms = releasedMsOrDefault
        movie.runtime_min = runtimeMinOrDefault
        movie.poster = poster
        movie.in_collection = inCollectionOrDefault
        movie.in_watchlist = inWatchlistOrDefault
        movie.watched = watchedOrDefault
        movie.plays = playsOrDefault
        movie.last_updated_ms = lastUpdatedOrDefault
        if (isFullDump) {
            movie.overview = overview
        }
        return movie
    }
}
