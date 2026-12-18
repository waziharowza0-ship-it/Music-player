
package com.raju.bassplayer

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object LyricsHelper {

    data class Result(
        val lyrics: String,
        val synced: Boolean
    )

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    private fun encodePath(value: String): String =
        encode(value).replace("+", "%20")

    private fun request(address: String): String? {
        val connection =
            URL(address).openConnection() as HttpURLConnection

        return try {
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.requestMethod = "GET"
            connection.setRequestProperty(
                "User-Agent",
                "RAJU-Music-Player/2.0"
            )

            if (connection.responseCode == 200) {
                connection.inputStream.bufferedReader()
                    .use { it.readText() }
            } else {
                null
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun readLyrics(json: JSONObject): Result? {
        if (json.optBoolean("instrumental", false)) {
            return null
        }

        val synced = json.optString("syncedLyrics", "")
        val plain = json.optString("plainLyrics", "")
        val lyrics = synced.ifBlank { plain }

        return if (lyrics.isNotBlank() && lyrics != "null") {
            Result(lyrics, synced.isNotBlank())
        } else null
    }

    private fun normalize(value: String): String =
        value.lowercase()
            .replace(Regex("[^a-z0-9]"), "")

    private fun fetchLrclib(
        title: String,
        artist: String,
        durationMs: Int
    ): Result? {
        var result: Result? = null

        if (artist.isNotBlank()) {
            val seconds =
                (durationMs / 1000).coerceIn(1, 3600)

            val address =
                "https://lrclib.net/api/get" +
                "?track_name=${encode(title)}" +
                "&artist_name=${encode(artist)}" +
                "&duration=$seconds"

            val response = request(address)

            if (!response.isNullOrBlank()) {
                result = readLyrics(JSONObject(response))
            }
        }

        if (result == null || !result.synced) {
            val address =
                "https://lrclib.net/api/search" +
                "?track_name=${encode(title)}" +
                if (artist.isNotBlank()) {
                    "&artist_name=${encode(artist)}"
                } else ""

            val response = request(address)

            if (!response.isNullOrBlank()) {
                val array = JSONArray(response)
                val wantedTitle = normalize(title)
                val wantedArtist = normalize(artist)

                var best: JSONObject? = null
                var bestScore = -1

                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue

                    val foundTitle =
                        normalize(item.optString("trackName"))

                    val foundArtist =
                        normalize(item.optString("artistName"))

                    if (foundTitle != wantedTitle) continue

                    var score = 10

                    if (wantedArtist.isNotBlank()) {
                        if (foundArtist == wantedArtist) {
                            score += 10
                        } else if (
                            foundArtist.contains(wantedArtist) ||
                            wantedArtist.contains(foundArtist)
                        ) {
                            score += 5
                        } else continue
                    }

                    val foundDuration =
                        item.optInt("duration", 0)

                    val wantedDuration = durationMs / 1000

                    if (foundDuration > 0 && wantedDuration > 0) {
                        if (kotlin.math.abs(
                                foundDuration - wantedDuration
                            ) <= 5
                        ) {
                            score += 5
                        }
                    }

                    if (score > bestScore) {
                        bestScore = score
                        best = item
                    }
                }

                if (best != null) {
                    val found = readLyrics(best!!)
                    if (found != null &&
                        (result == null || found.synced)
                    ) {
                        result = found
                    }
                }
            }
        }

        return result
    }

    private fun fetchLyricsOvh(
        title: String,
        artist: String
    ): Result? {
        if (artist.isBlank() || title.isBlank()) return null

        val address =
            "https://api.lyrics.ovh/v1/" +
            "${encodePath(artist)}/${encodePath(title)}"

        val response = request(address) ?: return null
        val lyrics = JSONObject(response).optString("lyrics", "")

        return if (lyrics.isNotBlank()) {
            Result(lyrics, false)
        } else null
    }

    fun fetch(
        title: String,
        artist: String,
        durationMs: Int,
        callback: (Result?) -> Unit
    ) {
        Thread {
            var result: Result? = null

            try {
                val cleanTitle = title.trim()
                val cleanArtist = artist.trim()

                if (cleanTitle.isNotBlank()) {
                    result = fetchLrclib(
                        cleanTitle,
                        cleanArtist,
                        durationMs
                    )

                    if (result == null) {
                        result = fetchLyricsOvh(
                            cleanTitle,
                            cleanArtist
                        )
                    }
                }
            } catch (_: Exception) {
                result = null
            }

            callback(result)
        }.start()
    }
}
