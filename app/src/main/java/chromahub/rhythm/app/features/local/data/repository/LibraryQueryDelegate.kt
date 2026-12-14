/*
 * SPDX-FileCopyrightText: 2024-2026 Anjishnu Nandi <https://github.com/cromaguy>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package chromahub.rhythm.app.features.local.data.repository

import android.os.Environment
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import chromahub.rhythm.app.features.local.data.database.FtsQuerySanitizer
import chromahub.rhythm.app.features.local.data.database.dao.ArtistDao
import chromahub.rhythm.app.features.local.data.database.dao.SongDao
import chromahub.rhythm.app.features.local.data.database.entity.toArtist
import chromahub.rhythm.app.features.local.data.database.entity.toSong
import chromahub.rhythm.app.shared.data.model.Artist
import chromahub.rhythm.app.shared.data.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

/**
 * Pure and Room-backed query helpers split from [MusicRepositoryImpl] for clean pagination,
 * FTS4 search delegation, and deterministic folder/album-artist grouping keys.
 */
class LibraryQueryDelegate(
    private val songDao: SongDao,
    private val artistDao: ArtistDao
) {
    fun getPaginatedSongs(): Flow<PagingData<Song>> = Pager(
        config = PagingConfig(pageSize = 50, enablePlaceholders = true),
        pagingSourceFactory = { songDao.getSongsPagingSource() }
    ).flow.map { pagingData -> pagingData.map { it.toSong() } }

    fun getPaginatedSongsSearch(query: String): Flow<PagingData<Song>> {
        val trimmedQuery = query.trim()
        val ftsQuery = FtsQuerySanitizer.buildPrefixMatchQuery(trimmedQuery)
        return Pager(
            config = PagingConfig(pageSize = 50, enablePlaceholders = true),
            pagingSourceFactory = {
                when {
                    trimmedQuery.isEmpty() -> songDao.getSongsPagingSource()
                    ftsQuery.isNotEmpty() -> songDao.getSongsPagingSourceFtsSearch(ftsQuery)
                    else -> songDao.getSongsPagingSourceSearch(trimmedQuery)
                }
            }
        ).flow.map { pagingData -> pagingData.map { it.toSong() } }
    }

    fun getPaginatedArtists(groupByAlbumArtist: Boolean): Flow<PagingData<Artist>> = Pager(
        config = PagingConfig(pageSize = 50, enablePlaceholders = true),
        pagingSourceFactory = { artistDao.getArtistsPagingSource(groupByAlbumArtist) }
    ).flow.map { pagingData -> pagingData.map { it.toArtist() } }

    companion object {
        private val PRIMARY_ARTIST_REGEX = Regex("""(?i)\s+(feat\.|ft\.|featuring|with|and|&)\s+.*""")
        private val DISC_FOLDER_REGEX = Regex("""/(?:cd|disc|disk)\s*\d+$""", RegexOption.IGNORE_CASE)
        private val GENERIC_DIRECTORY_NAMES = setOf(
            "download", "downloads", "music", "audio", "media",
            "bluetooth", "internal storage", "sdcard", "0", "emulated"
        )

        // Memoria de resultados: estas funciones son puras y se llaman una vez por cancion,
        // pero casi todas las canciones comparten carpeta / artista (arranque mas rapido).
        private const val MAX_MEMO = 50_000
        private val ROOT_FOLDER_MEMO = java.util.concurrent.ConcurrentHashMap<String, String>()
        private val GENERIC_DIR_MEMO = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
        private val PRIMARY_ARTIST_MEMO = java.util.concurrent.ConcurrentHashMap<String, String>()

        fun getRootAlbumFolder(path: String?): String? {
            if (path.isNullOrBlank()) return null
            val parent = path.substringBeforeLast('/', "")
            if (parent.isBlank()) return null
            ROOT_FOLDER_MEMO[parent]?.let { cached -> return cached.takeIf { it.isNotEmpty() } }
            val normalized = DISC_FOLDER_REGEX.replace(parent, "")
            val result = normalized.lowercase(Locale.ROOT).takeIf { it.isNotBlank() }
            if (ROOT_FOLDER_MEMO.size > MAX_MEMO) ROOT_FOLDER_MEMO.clear()
            ROOT_FOLDER_MEMO[parent] = result ?: ""
            return result
        }

        fun isGenericRootDirectory(folderPath: String): Boolean {
            GENERIC_DIR_MEMO[folderPath]?.let { return it }
            val result = computeIsGenericRootDirectory(folderPath)
            if (GENERIC_DIR_MEMO.size > MAX_MEMO) GENERIC_DIR_MEMO.clear()
            GENERIC_DIR_MEMO[folderPath] = result
            return result
        }

        private fun computeIsGenericRootDirectory(folderPath: String): Boolean {
            val trimmed = folderPath.trimEnd('/').lowercase(Locale.ROOT)
            if (trimmed.isEmpty()) return false
            val externalRoot = runCatching {
                Environment.getExternalStorageDirectory()?.path?.trimEnd('/')?.lowercase(Locale.ROOT)
            }.getOrNull()?.takeIf { it.isNotEmpty() }
            if (externalRoot != null) {
                if (trimmed == externalRoot) return true
                if (trimmed.startsWith("$externalRoot/")) {
                    val rel = trimmed.removePrefix("$externalRoot/")
                    if (!rel.contains('/') && rel in GENERIC_DIRECTORY_NAMES) return true
                }
            }
            val segments = trimmed.trimStart('/').split('/').filter { it.isNotEmpty() }
            return when {
                segments == listOf("storage") ||
                    segments == listOf("storage", "emulated") ||
                    (segments.size == 3 && segments[0] == "storage" && segments[1] == "emulated") ||
                    segments == listOf("sdcard") ||
                    segments == listOf("mnt", "sdcard") -> true
                segments.size == 4 && segments[0] == "storage" && segments[1] == "emulated" ->
                    segments[3] in GENERIC_DIRECTORY_NAMES
                segments.size == 2 && segments[0] == "sdcard" ->
                    segments[1] in GENERIC_DIRECTORY_NAMES
                segments.size == 3 && segments[0] == "mnt" && segments[1] == "sdcard" ->
                    segments[2] in GENERIC_DIRECTORY_NAMES
                segments.size == 2 && segments[0] == "storage" -> true
                segments.size == 3 && segments[0] == "storage" ->
                    segments[2] in GENERIC_DIRECTORY_NAMES
                else -> false
            }
        }

        fun extractPrimaryArtist(artistStr: String): String {
            PRIMARY_ARTIST_MEMO[artistStr]?.let { return it }
            val trimmed = artistStr.trim()
            val result = if (trimmed.isBlank() || trimmed.equals("<unknown>", ignoreCase = true)) {
                "Unknown Artist"
            } else {
                val main = trimmed.replace(PRIMARY_ARTIST_REGEX, "").trim()
                if (main.isNotBlank()) main else trimmed
            }
            if (PRIMARY_ARTIST_MEMO.size > MAX_MEMO) PRIMARY_ARTIST_MEMO.clear()
            PRIMARY_ARTIST_MEMO[artistStr] = result
            return result
        }

        fun getAlbumGroupingKey(song: Song): String {
            val normAlbum = song.album.trim().lowercase(Locale.ROOT).ifBlank { "unknown album" }
            val rootAlbumFolder = getRootAlbumFolder(song.path)
            val isGeneric = rootAlbumFolder != null && isGenericRootDirectory(rootAlbumFolder)
            if (rootAlbumFolder != null && !isGeneric) {
                return "folder_${rootAlbumFolder}|${normAlbum}"
            }
            val normAlbumArtist = song.albumArtist?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                ?.lowercase(Locale.ROOT)
            if (normAlbumArtist != null) {
                return "albumartist_${normAlbumArtist}|${normAlbum}"
            }
            val primaryArtist = extractPrimaryArtist(song.artist).lowercase(Locale.ROOT)
            if (primaryArtist.isNotBlank() && primaryArtist != "unknown artist") {
                return "artist_${primaryArtist}|${normAlbum}"
            }
            val normAlbumId = song.albumId.trim().takeIf { it.isNotBlank() && it != "0" && it != "-1" }
            if (normAlbumId != null && normAlbumId.all { it.isDigit() }) {
                return "mediastore_${normAlbumId}|${normAlbum}"
            }
            if (rootAlbumFolder != null) {
                return "folder_${rootAlbumFolder}|${normAlbum}"
            }
            return "artist_${primaryArtist}|${normAlbum}"
        }
    }
}
