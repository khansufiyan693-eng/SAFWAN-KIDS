package com.safwankids.studio

import org.json.JSONArray
import org.json.JSONObject

/**
 * Provider-independent publishing state. Provider credentials and remote calls are
 * deliberately kept out of this model so account setup can happen after app prep.
 */
data class PublishTarget(
    val platform: String,
    val status: String = STATUS_CREDENTIALS_PENDING,
    val remoteId: String? = null,
    val remoteUrl: String? = null,
    val error: String? = null
) {
    companion object {
        const val STATUS_CREDENTIALS_PENDING = "credentials_pending"
        const val STATUS_READY = "ready"
        const val STATUS_UPLOADING = "uploading"
        const val STATUS_PUBLISHED = "published"
        const val STATUS_FAILED = "failed"
    }

    fun toJson() = JSONObject()
        .put("platform", platform)
        .put("status", status)
        .put("remoteId", remoteId ?: JSONObject.NULL)
        .put("remoteUrl", remoteUrl ?: JSONObject.NULL)
        .put("error", error ?: JSONObject.NULL)

    companion object Parser {
        fun fromJson(value: JSONObject) = PublishTarget(
            platform = value.optString("platform"),
            status = value.optString("status", STATUS_CREDENTIALS_PENDING),
            remoteId = value.optString("remoteId").takeIf { it.isNotBlank() && it != "null" },
            remoteUrl = value.optString("remoteUrl").takeIf { it.isNotBlank() && it != "null" },
            error = value.optString("error").takeIf { it.isNotBlank() && it != "null" }
        )
    }
}

data class PublishPlan(
    val id: String,
    val scriptId: String,
    val title: String,
    val description: String,
    val category: String,
    val mediaUri: String?,
    val playlistId: String?,
    val playlistTitle: String,
    val createdAt: Long,
    val targets: List<PublishTarget>
) {
    fun toJson() = JSONObject()
        .put("id", id)
        .put("scriptId", scriptId)
        .put("title", title)
        .put("description", description)
        .put("category", category)
        .put("mediaUri", mediaUri ?: JSONObject.NULL)
        .put("playlistId", playlistId ?: JSONObject.NULL)
        .put("playlistTitle", playlistTitle)
        .put("createdAt", createdAt)
        .put("targets", JSONArray().also { array -> targets.forEach { array.put(it.toJson()) } })

    companion object {
        fun fromJson(value: JSONObject): PublishPlan {
            val targets = mutableListOf<PublishTarget>()
            val array = value.optJSONArray("targets") ?: JSONArray()
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let { targets += PublishTarget.fromJson(it) }
            }
            return PublishPlan(
                id = value.optString("id"),
                scriptId = value.optString("scriptId"),
                title = value.optString("title"),
                description = value.optString("description"),
                category = value.optString("category"),
                mediaUri = value.optString("mediaUri").takeIf { it.isNotBlank() && it != "null" },
                playlistId = value.optString("playlistId").takeIf { it.isNotBlank() && it != "null" },
                playlistTitle = value.optString("playlistTitle"),
                createdAt = value.optLong("createdAt"),
                targets = targets
            )
        }
    }
}

/** Local durable queue and category-to-playlist mapping. No network calls are made here. */
class PublishingStore(private val preferences: android.content.SharedPreferences) {
    companion object {
        private const val KEY_QUEUE = "publishing_queue_v1"
        private const val KEY_PLAYLISTS = "youtube_playlist_map_v1"
    }

    @Synchronized
    fun plans(): List<PublishPlan> {
        val raw = preferences.getString(KEY_QUEUE, "[]") ?: "[]"
        val array = JSONArray(raw)
        return buildList {
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let { add(PublishPlan.fromJson(it)) }
            }
        }
    }

    @Synchronized
    fun add(plan: PublishPlan): Boolean {
        val current = plans()
        // Prevent the same script from being queued twice while it is awaiting upload.
        if (current.any { it.scriptId == plan.scriptId && it.targets.any { t -> t.status != PublishTarget.STATUS_PUBLISHED } }) {
            return false
        }
        savePlans(current + plan)
        return true
    }

    @Synchronized
    fun update(plan: PublishPlan) {
        savePlans(plans().map { if (it.id == plan.id) plan else it })
    }

    @Synchronized
    fun playlistId(category: String): String? =
        JSONObject(preferences.getString(KEY_PLAYLISTS, "{}") ?: "{}")
            .optString(category).takeIf { it.isNotBlank() && it != "null" }

    @Synchronized
    fun savePlaylist(category: String, playlistId: String) {
        val map = JSONObject(preferences.getString(KEY_PLAYLISTS, "{}") ?: "{}")
        map.put(category, playlistId)
        preferences.edit().putString(KEY_PLAYLISTS, map.toString()).apply()
    }

    private fun savePlans(plans: List<PublishPlan>) {
        val array = JSONArray()
        plans.forEach { array.put(it.toJson()) }
        preferences.edit().putString(KEY_QUEUE, array.toString()).apply()
    }
}
