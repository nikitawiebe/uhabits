package dev.nikitaw.loop.sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HubClient {
    fun pushHabit(hubUrl: String, token: String, habit: HabitMetadata) {
        val body = JSONObject().apply {
            put("key", habit.key)
            put("name", habit.name)
            put("type", habit.type)
            put("unit", habit.unit ?: JSONObject.NULL)
            put("target_daily", habit.targetDaily ?: JSONObject.NULL)
            put("archived", habit.archived)
            put("source", SyncCommandListener.SOURCE)
        }.toString()
        request(hubUrl, token, "/v1/habits", "POST", body)
    }

    fun push(hubUrl: String, token: String, events: List<SyncEvent>) {
        require(events.isNotEmpty())
        val body = JSONArray().apply {
            events.forEach { put(it.toJson()) }
        }.toString()
        request(hubUrl, token, "/v1/events", "POST", body)
    }

    fun pull(hubUrl: String, token: String, cursor: Long): PullPage {
        val response = request(
            hubUrl,
            token,
            "/v1/events?since=$cursor&limit=$PULL_LIMIT",
            "GET"
        )
        val json = JSONObject(response)
        val events = json.getJSONArray("events")
        return PullPage(
            events = buildList {
                for (index in 0 until events.length()) {
                    val event = events.getJSONObject(index)
                    add(PulledEvent(event.toSyncEvent(), event.getLong("seq")))
                }
            },
            nextCursor = json.getLong("next_since")
        )
    }

    private fun request(
        hubUrl: String,
        token: String,
        path: String,
        method: String,
        body: String? = null
    ): String {
        val connection = URL(hubUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = method
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw HubHttpException(status)
            response
        } catch (error: IOException) {
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun SyncEvent.toJson() = JSONObject().apply {
        put("id", id)
        put("habit_key", habitKey)
        put("day", day)
        put("op", op.wireName)
        put("value", value)
        put("client_ts", clientTimestamp)
        put("source", source)
        put("device", device)
        put("note", note ?: JSONObject.NULL)
    }

    private fun JSONObject.toSyncEvent() = SyncEvent(
        id = getString("id"),
        habitKey = getString("habit_key"),
        day = getString("day"),
        op = SyncEvent.Operation.fromWireName(getString("op")),
        value = getInt("value"),
        clientTimestamp = getLong("client_ts"),
        source = getString("source"),
        device = if (isNull("device")) "" else getString("device"),
        note = if (isNull("note")) null else getString("note")
    )

    class HubHttpException(val statusCode: Int) : IOException("Hub returned HTTP $statusCode")

    companion object {
        const val PULL_LIMIT = 500
        private const val TIMEOUT_MILLIS = 15_000
    }
}
