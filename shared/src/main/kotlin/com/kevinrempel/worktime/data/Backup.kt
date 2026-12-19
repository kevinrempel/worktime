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
    val tasks: List<DayTask>,
    val contracts: List<Contract>,
    val activities: List<Activity>,
    val companyDays: List<CompanyDay>,
)

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * JSON format of a backup file. Bump [VERSION] only for changes older apps can't read.
 * Version 1 (3.1): notes as text per day, no contracts/activities. Version 2 (3.2): what's below.
 * Files of version 1 are still read.
 */
object BackupCodec {
    const val FORMAT = "worktime-backup"
    const val VERSION = 2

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
                .put("samsungPill", d.settings.samsungPill)
                .put("vacationCarryOverDays", d.settings.vacationCarryOverDays)
                .put("profile", JSONObject()
                    .put("name", d.settings.profile.name).put("birthDate", d.settings.profile.birthDate)
                    .put("insuranceNumber", d.settings.profile.insuranceNumber).put("secretaryEmail", d.settings.profile.secretaryEmail))
                .put("mail", JSONObject()
                    .put("host", d.settings.mail.host).put("port", d.settings.mail.port).put("security", d.settings.mail.security)
                    .put("user", d.settings.mail.user).put("from", d.settings.mail.from).put("language", d.settings.mail.language)
                    .put("resumeMail", d.settings.mail.resumeMail))
                .put("sickLeave", d.settings.sickLeave?.let {
                    JSONObject().put("from", it.from).put("until", it.until).put("reportedAt", it.reportedAt)
                } ?: JSONObject.NULL)
                .put("calendarIgnored", JSONArray(d.settings.calendarIgnored)))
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
                    .put("source", it.source ?: JSONObject.NULL)
            }))
            .put("breaks", JSONArray(d.breaks.map {
                JSONObject().put("id", it.id).put("sessionId", it.sessionId).put("startTime", it.startTime)
                    .put("endTime", it.endTime ?: JSONObject.NULL)
            }))
            .put("daysOff", JSONArray(d.daysOff.map { JSONObject().put("date", it.date).put("type", it.type.name).put("source", it.source ?: JSONObject.NULL) }))
            .put("tasks", JSONArray(d.tasks.map {
                JSONObject().put("id", it.id).put("date", it.date).put("position", it.position).put("text", it.text)
                    .put("minutes", it.minutes ?: JSONObject.NULL).put("activityId", it.activityId)
                    .put("source", it.source ?: JSONObject.NULL)
            }))
            .put("contracts", JSONArray(d.contracts.map {
                JSONObject().put("id", it.id).put("name", it.name).put("validFrom", it.validFrom)
                    .put("validUntil", it.validUntil ?: JSONObject.NULL).put("targets", it.targets).put("vacationDays", it.vacationDays)
            }))
            .put("activities", JSONArray(d.activities.map {
                JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon).put("color", it.color)
                    .put("sortOrder", it.sortOrder).put("archived", it.archived).put("defaultKey", it.defaultKey ?: JSONObject.NULL)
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
                vacationCarryOverDays = s.optDouble("vacationCarryOverDays", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                profile = s.optJSONObject("profile")?.let {
                    Profile(it.optString("name"), it.optString("birthDate"), it.optString("insuranceNumber"), it.optString("secretaryEmail"))
                } ?: Profile(),
                mail = s.optJSONObject("mail")?.let {
                    MailSettings(
                        host = it.optString("host"), port = it.optInt("port", 587), security = it.optString("security", "STARTTLS"),
                        user = it.optString("user"), from = it.optString("from"), language = it.optString("language", "de"),
                        resumeMail = it.optBoolean("resumeMail", true),
                    )
                } ?: MailSettings(),
                calendarIgnored = s.optJSONArray("calendarIgnored")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
                sickLeave = s.optJSONObject("sickLeave")?.let {
                    SickLeave(LocalDate.parse(it.getString("from")).toString(), LocalDate.parse(it.getString("until")).toString(), it.optLong("reportedAt"))
                },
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
                    source = it.optStringOrNull("source"),
                )
            }
            val breaks = root.getJSONArray("breaks").objects().map {
                BreakEntry(it.getLong("id"), it.getLong("sessionId"), it.getLong("startTime"), it.optLongOrNull("endTime"))
            }
            val daysOff = root.getJSONArray("daysOff").objects().map {
                DayOff(LocalDate.parse(it.getString("date")).toString(), DayType.valueOf(it.getString("type")), it.optStringOrNull("source"))
            }
            val tasks: List<DayTask>
            val contracts: List<Contract>
            val activities: List<Activity>
            val companyDays: List<CompanyDay>
            if (version == 1) {
                // 3.1: one text per day, one point per line; hours were in the settings.
                tasks = root.getJSONArray("notes").objects().flatMap { n ->
                    val date = LocalDate.parse(n.getString("date")).toString()
                    n.getString("text").lines().map { it.trim() }.filter { it.isNotEmpty() }
                        .mapIndexed { i, line -> DayTask(date = date, position = i, text = line) }
                }.mapIndexed { i, t -> t.copy(id = i + 1L) }
                val firstEntry = sessions.minOfOrNull { TimeCalc.dateOf(it.startTime) }
                val from = listOfNotNull(settings.trackingStart, firstEntry).min()
                contracts = listOf(Contract(id = 1, validFrom = from.toString(), targets = Contract.joinTargets(targets)))
                activities = Activity.DEFAULTS
                companyDays = emptyList()
            } else {
                tasks = root.getJSONArray("tasks").objects().map {
                    DayTask(
                        id = it.optLong("id"), date = LocalDate.parse(it.getString("date")).toString(), position = it.getInt("position"),
                        text = it.getString("text"), minutes = if (it.isNull("minutes")) null else it.getInt("minutes"),
                        activityId = it.optLong("activityId", Activity.WORK),
                        source = it.optStringOrNull("source"),
                    )
                }
                contracts = root.getJSONArray("contracts").objects().map {
                    Contract(
                        id = it.getLong("id"), name = it.optString("name"), validFrom = LocalDate.parse(it.getString("validFrom")).toString(),
                        validUntil = it.optStringOrNull("validUntil")?.let { u -> LocalDate.parse(u).toString() },
                        targets = Contract.joinTargets(Contract.parseTargets(it.getString("targets"))),
                        vacationDays = it.optDouble("vacationDays", 0.0),
                    )
                }
                activities = root.getJSONArray("activities").objects().map {
                    Activity(
                        id = it.getLong("id"), name = it.getString("name"), icon = it.getString("icon"), color = it.getString("color"),
                        sortOrder = it.optInt("sortOrder"), archived = it.optBoolean("archived"), defaultKey = it.optStringOrNull("defaultKey"),
                    )
                }
                companyDays = root.getJSONArray("companyDays").let { a ->
                    (0 until a.length()).map { i ->
                        val md = a.getString(i)
                        if (!Regex("""\d{2}-\d{2}""").matches(md)) throw BackupException("damaged file (company day $md)")
                        CompanyDay(md)
                    }
                }
            }
            val sessionIds = sessions.map { it.id }.toSet()
            if (sessionIds.size != sessions.size || places.map { it.id }.toSet().size != places.size) throw BackupException("damaged file (duplicate entries)")
            if (breaks.any { it.sessionId !in sessionIds }) throw BackupException("damaged file (break without entry)")
            if (sessions.count { it.endTime == null } > 1) throw BackupException("damaged file (more than one open entry)")
            if (contracts.map { it.id }.toSet().size != contracts.size || activities.map { it.id }.toSet().size != activities.size ||
                tasks.map { it.id }.toSet().size != tasks.size)
                throw BackupException("damaged file (duplicate entries)")
            return BackupData(
                createdAt = root.optLong("createdAt"), appVersion = root.optString("appVersion"),
                settings = settings, places = places, tags = tags, sessions = sessions, breaks = breaks,
                daysOff = daysOff, tasks = tasks, contracts = contracts,
                activities = activities, companyDays = companyDays,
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
