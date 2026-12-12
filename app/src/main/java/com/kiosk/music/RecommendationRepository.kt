package com.kiosk.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

data class SuggestedTrack(
    val title: String,
    val artist: String,
    val album: String,
    val cover: String?,
    val preview: String?
)

object RecommendationRepository {
    // Deezer's public catalog API: recommendations are discovered by artist name.
    suspend fun findSimilar(artist: String): List<SuggestedTrack> = withContext(Dispatchers.IO) {
        if (artist.isBlank() || artist == "Локальный файл") return@withContext emptyList()
        val encoded = URLEncoder.encode(artist, "UTF-8")
        val search = getJson("https://api.deezer.com/search/artist?q=$encoded")
        val artists = search.optJSONArray("data") ?: return@withContext emptyList()
        if (artists.length() == 0) return@withContext emptyList()

        val artistId = artists.getJSONObject(0).optLong("id")
        if (artistId <= 0L) return@withContext emptyList()

        val related = getJson("https://api.deezer.com/artist/$artistId/related")
        val relatedArtists = related.optJSONArray("data") ?: return@withContext emptyList()
        val results = linkedMapOf<Long, SuggestedTrack>()

        // Collect top tracks from the original artist and a few related artists.
        val ids = mutableListOf<Pair<Long, String>>()
        ids.add(artistId to artist)
        for (i in 0 until minOf(relatedArtists.length(), 4)) {
            val a = relatedArtists.getJSONObject(i)
            val id = a.optLong("id")
            val name = a.optString("name")
            if (id > 0L && name.isNotBlank()) ids.add(id to name)
        }
        for ((id, name) in ids) {
            val top = getJson("https://api.deezer.com/artist/$id/top?limit=5")
            val tracks = top.optJSONArray("data") ?: continue
            for (i in 0 until tracks.length()) {
                val t = tracks.getJSONObject(i)
                val trackId = t.optLong("id")
                if (trackId > 0L) {
                    val album = t.optJSONObject("album")
                    results[trackId] = SuggestedTrack(
                        title = t.optString("title", "Без названия"),
                        artist = t.optJSONObject("artist")?.optString("name") ?: name,
                        album = album?.optString("title") ?: "",
                        cover = album?.optString("cover_medium"),
                        preview = t.optString("preview").takeIf { it.startsWith("http") }
                    )
                }
            }
        }
        results.values.take(20)
    }

    private fun getJson(address: String): JSONObject {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.requestMethod = "GET"
        return try {
            connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
        } finally {
            connection.disconnect()
        }
    }
}
