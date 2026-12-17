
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

    private fun request(address: String): String? {
        val connection =
            URL(address).openConnection() as HttpURLConnection

        return try {
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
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
        } else {
            null
        }
    }

    private fun normalize(value: String): String {
        return value.lowercase()
            .replace(Regex("[^a-z0-9]"), "")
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

                    // প্রথমে নির্দিষ্ট গান খোঁজা
                    if (cleanArtist.isNotBlank()) {
                        val seconds =
                            (durationMs / 1000).coerceIn(1, 3600)

                        val exactAddress =
                            "https://lrclib.net/api/get" +
                            "?track_name=${encode(cleanTitle)}" +
                            "&artist_name=${encode(cleanArtist)}" +
                            "&duration=$seconds"

                        val exactResponse =
                            request(exactAddress)

                        if (!exactResponse.isNullOrBlank()) {
                            result = readLyrics(
                                JSONObject(exactResponse)
                            )
                        }
                    }

                    // নির্দিষ্টভাবে না পেলে বিকল্প সার্চ
                    if (result == null) {
                        val searchAddress =
                            "https://lrclib.net/api/search" +
                            "?track_name=${encode(cleanTitle)}" +
                            if (cleanArtist.isNotBlank()) {
                                "&artist_name=${encode(cleanArtist)}"
                            } else {
                                ""
                            }

                        val response = request(searchAddress)

                        if (!response.isNullOrBlank()) {
                            val array = JSONArray(response)

                            val wantedTitle =
                                normalize(cleanTitle)

                            val wantedArtist =
                                normalize(cleanArtist)

                            var best: JSONObject? = null
                            var bestScore = -1

                            for (i in 0 until array.length()) {
                                val item = array.optJSONObject(i)
                                    ?: continue

                                val foundTitle = normalize(
                                    item.optString("trackName")
                                )

                                val foundArtist = normalize(
                                    item.optString("artistName")
                                )

                                if (foundTitle != wantedTitle) {
                                    continue
                                }

                                var score = 10

                                if (wantedArtist.isNotBlank()) {
                                    if (foundArtist == wantedArtist) {
                                        score += 10
                                    } else if (
                                        foundArtist.contains(wantedArtist) ||
                                        wantedArtist.contains(foundArtist)
                                    ) {
                                        score += 5
                                    } else {
                                        continue
                                    }
                                }

                                val foundDuration =
                                    item.optInt("duration", 0)

                                val wantedDuration =
                                    durationMs / 1000

                                if (foundDuration > 0 &&
                                    wantedDuration > 0
                                ) {
                                    val difference = kotlin.math.abs(
                                        foundDuration - wantedDuration
                                    )

                                    if (difference <= 5) {
                                        score += 5
                                    }
                                }

                                if (score > bestScore) {
                                    bestScore = score
                                    best = item
                                }
                            }

                            if (best != null) {
                                result = readLyrics(best!!)
                            }
                        }
                    }
                }

            } catch (_: Exception) {
                result = null
            }

            callback(result)

        }.start()
    }
}
