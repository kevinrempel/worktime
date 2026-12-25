package com.kevinrempel.worktime.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.MonthDay

/**
 * Everything WorkTime stores: all tables plus the settings. Written as one JSON file so people
 * and scripts can read it too, and restored on any phone with the same or a newer app.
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
    val tasks: List<DayTask>,
    val activities: List<Activity>,
    val hourChanges: List<HoursChange>,
    val companyDays: List<CompanyDay> = emptyList(),
)

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** JSON format of a backup file. Bump [VERSION] only for changes older apps can't read. */
object BackupCodec {
    const val FORMAT = "worktime-backup"
    const val VERSION = 1

    fun encode(d: BackupData): String {
        val st = d.settings
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("createdAt", d.createdAt)
            .put("appVersion", d.appVersion)
            .put("settings", JSONObject()
                .put("dailyTargetMinutes", JSONArray(st.dailyTargetMinutes))
                .put("trackingStart", st.trackingStart.toString())
                .put("startingBalanceMinutes", st.startingBalanceMinutes)
                .put("csvGermanFormat", st.csvGermanFormat)
                .put("holidayState", st.holidayState?.name ?: JSONObject.NULL)
                .put("overtimeOffDays", st.overtimeOffDays)
                .put("companyDaysOff", st.companyDaysOff)
                .put("vacationDaysPerYear", st.vacationDaysPerYear)
                .put("vacationCarryOver", st.vacationCarryOver)
                .put("vacationCarriedIn", st.vacationCarriedIn)
                .put("vacationCarryExpiry", AppSettings.formatExpiry(st.vacationCarryExpiry))
                .put("statusNotification", st.statusNotification)
                .put("samsungPill", st.samsungPill)
                .put("sickProfile", JSONObject().put("name", st.sickProfile.name)
                    .put("secretaryEmail", st.sickProfile.secretaryEmail).put("language", st.sickProfile.language))
                .put("sickLeave", st.sickLeave?.let { JSONObject().put("from", it.from).put("until", it.until).put("reportedAt", it.reportedAt) } ?: JSONObject.NULL))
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
            .put("activities", JSONArray(d.activities.map {
                JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon).put("color", it.color)
                    .put("sortOrder", it.sortOrder).put("archived", it.archived).put("defaultKey", it.defaultKey ?: JSONObject.NULL)
            }))
            .put("tasks", JSONArray(d.tasks.map {
                JSONObject().put("date", it.date).put("position", it.position).put("text", it.text)
                    .put("minutes", it.minutes ?: JSONObject.NULL).put("activityId", it.activityId)
            }))
            .put("hourChanges", JSONArray(d.hourChanges.map {
                JSONObject().put("validFrom", it.validFrom).put("targets", JSONArray(it.dailyTargetMinutes))
                    .put("vacationDays", it.vacationDays ?: JSONObject.NULL)
            }))
            .put("companyDays", JSONArray(d.companyDays.map { it.monthDay }))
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
            val targets = s.getJSONArray("dailyTargetMinutes").ints()
            if (targets.size != 7) throw BackupException("damaged settings")
            val settings = AppSettings(
                dailyTargetMinutes = targets,
                trackingStart = LocalDate.parse(s.getString("trackingStart")),
                startingBalanceMinutes = s.getInt("startingBalanceMinutes"),
                csvGermanFormat = s.optBoolean("csvGermanFormat", true),
                holidayState = s.optStringOrNull("holidayState")?.let { n -> GermanState.entries.firstOrNull { it.name == n } },
                overtimeOffDays = s.optBoolean("overtimeOffDays", false),
                companyDaysOff = s.optBoolean("companyDaysOff", false),
                vacationDaysPerYear = s.optInt("vacationDaysPerYear", 30),
                vacationCarryOver = s.optBoolean("vacationCarryOver", false),
                vacationCarriedIn = s.optInt("vacationCarriedIn", 0),
                vacationCarryExpiry = AppSettings.parseExpiry(s.optStringOrNull("vacationCarryExpiry")),
                statusNotification = s.optBoolean("statusNotification", true),
                samsungPill = s.optBoolean("samsungPill", false),
                sickProfile = s.optJSONObject("sickProfile")?.let {
                    SickProfile(it.optString("name"), it.optString("secretaryEmail"), it.optString("language", "de"))
                } ?: SickProfile(),
                sickLeave = s.optJSONObject("sickLeave")?.let { SickLeave(it.getString("from"), it.getString("until"), it.optLong("reportedAt")) },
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
            val activities = (root.optJSONArray("activities")?.objects() ?: emptyList()).map {
                Activity(
                    id = it.getLong("id"), name = it.getString("name"), icon = it.getString("icon"), color = it.getString("color"),
                    sortOrder = it.optInt("sortOrder"), archived = it.optBoolean("archived"), defaultKey = it.optStringOrNull("defaultKey"),
                )
            }.ifEmpty { Activity.DEFAULTS }
            val tasks = (root.optJSONArray("tasks")?.objects() ?: emptyList()).map {
                DayTask(
                    date = LocalDate.parse(it.getString("date")).toString(), position = it.getInt("position"),
                    text = it.getString("text"), minutes = it.optLongOrNull("minutes")?.toInt(),
                    activityId = it.optLong("activityId", Activity.WORK),
                )
            }
            val hourChanges = (root.optJSONArray("hourChanges")?.objects() ?: emptyList()).map {
                val t = it.getJSONArray("targets").ints()
                if (t.size != 7) throw BackupException("damaged working hours")
                HoursChange(
                    validFrom = LocalDate.parse(it.getString("validFrom")).toString(), targets = HoursChange.joinTargets(t),
                    vacationDays = it.optLongOrNull("vacationDays")?.toInt(),
                )
            }
            val companyDays = (root.optJSONArray("companyDays") ?: JSONArray()).let { a ->
                (0 until a.length()).map { CompanyDay.of(MonthDay.parse("--" + a.getString(it))) }
            }.distinct()
            val sessionIds = sessions.map { it.id }.toSet()
            if (sessionIds.size != sessions.size || places.map { it.id }.toSet().size != places.size) throw BackupException("damaged file (duplicate entries)")
            if (activities.map { it.id }.toSet().size != activities.size) throw BackupException("damaged file (duplicate activities)")
            if (breaks.any { it.sessionId !in sessionIds }) throw BackupException("damaged file (break without entry)")
            if (sessions.count { it.endTime == null } > 1) throw BackupException("damaged file (more than one open entry)")
            return BackupData(
                createdAt = root.optLong("createdAt"), appVersion = root.optString("appVersion"),
                settings = settings, places = places, tags = tags, sessions = sessions, breaks = breaks,
                daysOff = daysOff, tasks = tasks, activities = activities, hourChanges = hourChanges,
                companyDays = companyDays,
            )
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) { // JSONException, DateTimeParseException, IllegalArgumentException
            throw BackupException("damaged file", e)
        }
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.ints(): List<Int> = (0 until length()).map { getInt(it) }
    private fun JSONObject.optStringOrNull(key: String): String? = if (!has(key) || isNull(key)) null else getString(key)
    private fun JSONObject.optLongOrNull(key: String): Long? = if (!has(key) || isNull(key)) null else getLong(key)
}
