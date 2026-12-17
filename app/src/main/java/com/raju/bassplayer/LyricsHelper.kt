package com.raju.bassplayer

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object LyricsHelper {

    data class Result(
        val lyrics: String,
        val synced: Boolean
    )

    fun fetch(
        title: String,
        artist: String,
        durationMs: Int,
        callback: (Result?) -> Unit
    ) {
        Thread {
            var result: Result? = null

            try {
                fun encode(value: String) =
                    URLEncoder.encode(value, "UTF-8")

                val address =
                    "https://lrclib.net/api/get" +
                    "?track_name=${encode(title)}" +
                    "&artist_name=${encode(artist)}" +
                    "&duration=${(durationMs / 1000).coerceAtLeast(1)}"

                val connection =
                    URL(address).openConnection() as HttpURLConnection

                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.requestMethod = "GET"
                connection.setRequestProperty(
                    "User-Agent",
                    "RAJU-Music-Player/2.0"
                )

                try {
                    if (connection.responseCode == 200) {
                        val json = JSONObject(
                            connection.inputStream
                                .bufferedReader()
                                .use { it.readText() }
                        )

                        if (!json.optBoolean("instrumental", false)) {
                            val synced =
                                json.optString("syncedLyrics", "")

                            val plain =
                                json.optString("plainLyrics", "")

                            val lyrics = synced.ifBlank { plain }

                            if (lyrics.isNotBlank()) {
                                result = Result(
                                    lyrics,
                                    synced.isNotBlank()
                                )
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                result = null
            }

            callback(result)
        }.start()
    }
}
