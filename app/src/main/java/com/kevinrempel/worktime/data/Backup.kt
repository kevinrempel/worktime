package com.kevinrempel.worktime.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate

/**
 * Everything WorkTime stores: all tables plus the settings. Written as one JSON file so it
 * can be read by people and scripts too, and restored on any phone with the same or a newer app.
 */
data class BackupData(
    val createdAt: Long,
    val appVersion: String,
    val settings: AppSettings,
    val places: List<Place>,
    val tags: List<NfcTag>,
    val sessions: List<WorkSession>,
    val breaks: List<BreakEntry>,
    val daysOff: List<DayOff>,
    val notes: List<DayNote>,
)

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** JSON format of a backup file. Bump [VERSION] only for changes older apps can't read. */
object BackupCodec {
    const val FORMAT = "worktime-backup"
    const val VERSION = 1

    fun encode(d: BackupData): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("createdAt", d.createdAt)
            .put("appVersion", d.appVersion)
            .put("settings", JSONObject()
                .put("dailyTargetMinutes", JSONArray(d.settings.dailyTargetMinutes))
                .put("trackingStart", d.settings.trackingStart.toString())
                .put("startingBalanceMinutes", d.settings.startingBalanceMinutes)
                .put("csvGermanFormat", d.settings.csvGermanFormat)
                .put("holidaysEnabled", d.settings.holidaysEnabled)
                .put("statusNotification", d.settings.statusNotification)
                .put("samsungPill", d.settings.samsungPill))
            .put("places", JSONArray(d.places.map {
                JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon).put("color", it.color)
                    .put("sortOrder", it.sortOrder).put("archived", it.archived).put("sideTrip", it.sideTrip)
                    .put("defaultKey", it.defaultKey ?: JSONObject.NULL)
            }))
            .put("tags", JSONArray(d.tags.map {
                JSONObject().put("uid", it.uid).put("name", it.name).put("createdAt", it.createdAt).put("placeId", it.placeId)
            }))
            .put("sessions", JSONArray(d.sessions.map {
                JSONObject().put("id", it.id).put("startTime", it.startTime).put("endTime", it.endTime ?: JSONObject.NULL)
                    .put("tagIn", it.tagIn ?: JSONObject.NULL).put("tagOut", it.tagOut ?: JSONObject.NULL)
                    .put("placeId", it.placeId).put("returnPlaceId", it.returnPlaceId ?: JSONObject.NULL)
            }))
            .put("breaks", JSONArray(d.breaks.map {
                JSONObject().put("id", it.id).put("sessionId", it.sessionId).put("startTime", it.startTime)
                    .put("endTime", it.endTime ?: JSONObject.NULL)
            }))
            .put("daysOff", JSONArray(d.daysOff.map { JSONObject().put("date", it.date).put("type", it.type.name) }))
            .put("notes", JSONArray(d.notes.map { JSONObject().put("date", it.date).put("text", it.text) }))
        return root.toString(1)
    }

    /** Reads and checks a backup. Throws [BackupException] with a short reason if it can't be used. */
    fun decode(text: String): BackupData {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw BackupException("not a WorkTime backup", e)
        }
        if (root.optString("format") != FORMAT) throw BackupException("not a WorkTime backup")
        val version = root.optInt("version", -1)
        if (version < 1) throw BackupException("not a WorkTime backup")
        if (version > VERSION) throw BackupException("made by a newer WorkTime; update the app first")
        try {
            val s = root.getJSONObject("settings")
            val targets = s.getJSONArray("dailyTargetMinutes").let { a -> (0 until a.length()).map { a.getInt(it) } }
            if (targets.size != 7) throw BackupException("damaged settings")
            val settings = AppSettings(
                dailyTargetMinutes = targets,
                trackingStart = LocalDate.parse(s.getString("trackingStart")),
                startingBalanceMinutes = s.getInt("startingBalanceMinutes"),
                csvGermanFormat = s.optBoolean("csvGermanFormat", true),
                holidaysEnabled = s.optBoolean("holidaysEnabled", true),
                statusNotification = s.optBoolean("statusNotification", true),
                samsungPill = s.optBoolean("samsungPill", false),
            )
            val places = root.getJSONArray("places").objects().map {
                Place(
                    id = it.getLong("id"), name = it.getString("name"), icon = it.getString("icon"), color = it.getString("color"),
                    sortOrder = it.optInt("sortOrder"), archived = it.optBoolean("archived"), sideTrip = it.optBoolean("sideTrip"),
                    defaultKey = it.optStringOrNull("defaultKey"),
                )
            }
            val tags = root.getJSONArray("tags").objects().map {
                NfcTag(it.getString("uid"), it.getString("name"), it.getLong("createdAt"), it.getLong("placeId"))
            }
            val sessions = root.getJSONArray("sessions").objects().map {
                WorkSession(
                    id = it.getLong("id"), startTime = it.getLong("startTime"), endTime = it.optLongOrNull("endTime"),
                    tagIn = it.optStringOrNull("tagIn"), tagOut = it.optStringOrNull("tagOut"),
                    placeId = it.getLong("placeId"), returnPlaceId = it.optLongOrNull("returnPlaceId"),
                )
            }
            val breaks = root.getJSONArray("breaks").objects().map {
                BreakEntry(it.getLong("id"), it.getLong("sessionId"), it.getLong("startTime"), it.optLongOrNull("endTime"))
            }
            val daysOff = root.getJSONArray("daysOff").objects().map {
                DayOff(LocalDate.parse(it.getString("date")).toString(), DayType.valueOf(it.getString("type")))
            }
            val notes = root.getJSONArray("notes").objects().map {
                DayNote(LocalDate.parse(it.getString("date")).toString(), it.getString("text"))
            }
            val sessionIds = sessions.map { it.id }.toSet()
            if (sessionIds.size != sessions.size || places.map { it.id }.toSet().size != places.size) throw BackupException("damaged file (duplicate entries)")
            if (breaks.any { it.sessionId !in sessionIds }) throw BackupException("damaged file (break without entry)")
            if (sessions.count { it.endTime == null } > 1) throw BackupException("damaged file (more than one open entry)")
            return BackupData(
                createdAt = root.optLong("createdAt"), appVersion = root.optString("appVersion"),
                settings = settings, places = places, tags = tags, sessions = sessions, breaks = breaks,
                daysOff = daysOff, notes = notes,
            )
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) { // JSONException, DateTimeParseException, IllegalArgumentException
            throw BackupException("damaged file", e)
        }
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else getString(key)
    private fun JSONObject.optLongOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
}
