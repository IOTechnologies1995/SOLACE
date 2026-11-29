package com.example.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import com.example.model.DeviceActionKind
import com.example.model.ExecutedDeviceAction
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder
import java.util.Locale

private const val TAG = "SolaceDeviceController"

data class DeviceActionOutcome(
    val toolJson: JsonObject,
    val executedAction: ExecutedDeviceAction
)

/**
 * Play-compliant device and app controller using standard zero-permission Android Intents
 * (and normal SET_ALARM) with targeted manifest <queries>. Never uses AccessibilityService
 * or broad QUERY_ALL_PACKAGES permissions.
 */
class SolaceDeviceController(private val context: Context) {

    private val relaunchRegistry = mutableMapOf<String, () -> Boolean>()

    fun relaunchAction(actionId: String): Boolean {
        val launcher = relaunchRegistry[actionId] ?: return false
        return launcher.invoke()
    }

    fun openApp(rawAppName: String): DeviceActionOutcome {
        val cleanName = rawAppName.trim()
        val key = cleanName.lowercase(Locale.US)
        val intent = resolveAppIntent(key)

        return if (intent != null && launchIntentSafely(intent)) {
            val action = ExecutedDeviceAction(
                kind = DeviceActionKind.APP_LAUNCH,
                title = "Opened $cleanName",
                subtitle = "Launched on device",
                succeeded = true,
                canRelaunch = true
            )
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
            DeviceActionOutcome(
                toolJson = jsonResult(
                    status = "opened",
                    detail = "Successfully launched $cleanName on the device."
                ),
                executedAction = action
            )
        } else {
            val action = ExecutedDeviceAction(
                kind = DeviceActionKind.APP_LAUNCH,
                title = "Couldn't open $cleanName",
                subtitle = "App not installed on this device",
                succeeded = false,
                canRelaunch = false
            )
            DeviceActionOutcome(
                toolJson = jsonResult(
                    status = "not_found",
                    detail = "$cleanName does not appear to be installed on this device."
                ),
                executedAction = action
            )
        }
    }

    fun setTimer(seconds: Int, label: String?): DeviceActionOutcome {
        val clampedSeconds = seconds.coerceIn(1, 86_400)
        val timerLabel = label?.takeIf { it.isNotBlank() } ?: "Solace Timer"
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, clampedSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, timerLabel)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formattedDuration = formatDuration(clampedSeconds)
        val launched = launchIntentSafely(intent)
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.TIMER_ALARM,
            title = if (launched) "Timer · $formattedDuration" else "Timer unavailable",
            subtitle = timerLabel,
            succeeded = launched,
            canRelaunch = launched
        )
        if (launched) {
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "started" else "unavailable",
                detail = if (launched) {
                    "Opened Clock app with a $formattedDuration timer labeled '$timerLabel'."
                } else {
                    "No Clock app is available on this device to set a timer."
                }
            ),
            executedAction = action
        )
    }

    fun setAlarm(hour: Int, minute: Int, label: String?): DeviceActionOutcome {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val alarmLabel = label?.takeIf { it.isNotBlank() } ?: "Solace Alarm"
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, safeHour)
            putExtra(AlarmClock.EXTRA_MINUTES, safeMinute)
            putExtra(AlarmClock.EXTRA_MESSAGE, alarmLabel)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val timeFormatted = formatClockTime(safeHour, safeMinute)
        val launched = launchIntentSafely(intent)
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.TIMER_ALARM,
            title = if (launched) "Alarm · $timeFormatted" else "Alarm unavailable",
            subtitle = alarmLabel,
            succeeded = launched,
            canRelaunch = launched
        )
        if (launched) {
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened" else "unavailable",
                detail = if (launched) {
                    "Opened Clock app to set an alarm for $timeFormatted ($alarmLabel)."
                } else {
                    "No Clock app is available on this device to set an alarm."
                }
            ),
            executedAction = action
        )
    }

    fun navigateOrSearchMaps(destination: String, navigate: Boolean): DeviceActionOutcome {
        val cleanDest = destination.trim()
        val encoded = URLEncoder.encode(cleanDest, "UTF-8")
        val primaryUri = if (navigate) {
            Uri.parse("google.navigation:q=$encoded")
        } else {
            Uri.parse("geo:0,0?q=$encoded")
        }
        val primaryIntent = Intent(Intent.ACTION_VIEW, primaryUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackWebIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val effectiveIntent = if (launchIntentSafely(primaryIntent)) {
            primaryIntent
        } else if (launchIntentSafely(fallbackWebIntent)) {
            fallbackWebIntent
        } else {
            null
        }

        val launched = effectiveIntent != null
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.NAVIGATION,
            title = if (navigate) "Navigate · $cleanDest" else "Maps · $cleanDest",
            subtitle = if (launched) "Opened in Maps" else "No maps app available",
            succeeded = launched,
            canRelaunch = launched
        )
        if (effectiveIntent != null) {
            relaunchRegistry[action.id] = { launchIntentSafely(effectiveIntent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened" else "unavailable",
                detail = if (launched) {
                    "Opened Maps for '$cleanDest'."
                } else {
                    "Could not find a Maps or browser app on this device."
                }
            ),
            executedAction = action
        )
    }

    fun composeTextMessage(recipient: String, message: String): DeviceActionOutcome {
        val cleanRecipient = recipient.trim()
        val cleanMessage = message.trim()
        val uri = Uri.parse("smsto:${Uri.encode(cleanRecipient)}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", cleanMessage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = launchIntentSafely(intent)
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.COMMUNICATION,
            title = "Message · ${cleanRecipient.ifBlank { "New SMS" }}",
            subtitle = cleanMessage.take(48).ifBlank { "Opened messaging app" },
            succeeded = launched,
            canRelaunch = launched
        )
        if (launched) {
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened_composer" else "unavailable",
                detail = if (launched) {
                    "Opened the Messages app with the text prefilled for user review and sending."
                } else {
                    "No messaging app was found on this device."
                }
            ),
            executedAction = action
        )
    }

    fun dialPhone(phoneNumber: String): DeviceActionOutcome {
        val cleanNumber = phoneNumber.trim()
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(cleanNumber)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = launchIntentSafely(intent)
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.COMMUNICATION,
            title = "Dial · $cleanNumber",
            subtitle = if (launched) "Opened Phone dialer" else "Dialer unavailable",
            succeeded = launched,
            canRelaunch = launched
        )
        if (launched) {
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened_dialer" else "unavailable",
                detail = if (launched) {
                    "Opened the Phone dialer with $cleanNumber ready to call."
                } else {
                    "No Phone dialer app is available on this device."
                }
            ),
            executedAction = action
        )
    }

    fun composeEmail(to: String?, subject: String?, body: String?): DeviceActionOutcome {
        val cleanTo = to?.trim().orEmpty()
        val cleanSubject = subject?.trim().orEmpty()
        val cleanBody = body?.trim().orEmpty()
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(cleanTo)}")).apply {
            if (cleanSubject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, cleanSubject)
            if (cleanBody.isNotBlank()) putExtra(Intent.EXTRA_TEXT, cleanBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = launchIntentSafely(intent)
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.COMMUNICATION,
            title = "Email · ${cleanTo.ifBlank { "Draft" }}",
            subtitle = cleanSubject.ifBlank { "Opened email composer" },
            succeeded = launched,
            canRelaunch = launched
        )
        if (launched) {
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened_composer" else "unavailable",
                detail = if (launched) {
                    "Opened email composer with the draft ready for review."
                } else {
                    "No email app was found on this device."
                }
            ),
            executedAction = action
        )
    }

    fun playOrSearchMedia(query: String, appHint: String?): DeviceActionOutcome {
        val cleanQuery = query.trim()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val hint = appHint?.trim()?.lowercase(Locale.US).orEmpty()

        val candidates = buildList {
            when {
                hint.contains("youtube music") -> {
                    add(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://music.youtube.com/search?q=$encoded")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
                hint.contains("youtube") -> {
                    add(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.youtube.com/results?search_query=$encoded")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
                hint.contains("spotify") -> {
                    add(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("spotify:search:$encoded")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                    add(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://open.spotify.com/search/$encoded")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
            }
            add(
                Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                    putExtra(android.app.SearchManager.QUERY, cleanQuery)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            add(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=$encoded")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            )
        }

        val launchedIntent = candidates.firstOrNull { launchIntentSafely(it) }
        val launched = launchedIntent != null
        val sourceLabel = appHint?.takeIf { it.isNotBlank() } ?: "Media"
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.MEDIA,
            title = "$sourceLabel · $cleanQuery",
            subtitle = if (launched) "Launched playback search" else "No media app available",
            succeeded = launched,
            canRelaunch = launched
        )
        if (launchedIntent != null) {
            relaunchRegistry[action.id] = { launchIntentSafely(launchedIntent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened" else "unavailable",
                detail = if (launched) {
                    "Opened $sourceLabel search for '$cleanQuery'."
                } else {
                    "Could not find a media or browser app to play '$cleanQuery'."
                }
            ),
            executedAction = action
        )
    }

    fun createCalendarEvent(
        title: String,
        description: String?,
        location: String?
    ): DeviceActionOutcome {
        val cleanTitle = title.trim()
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, cleanTitle)
            if (!description.isNullOrBlank()) {
                putExtra(CalendarContract.Events.DESCRIPTION, description.trim())
            }
            if (!location.isNullOrBlank()) {
                putExtra(CalendarContract.Events.EVENT_LOCATION, location.trim())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = launchIntentSafely(intent)
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.CALENDAR,
            title = "Calendar · $cleanTitle",
            subtitle = location?.takeIf { it.isNotBlank() } ?: "Opened event editor",
            succeeded = launched,
            canRelaunch = launched
        )
        if (launched) {
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened" else "unavailable",
                detail = if (launched) {
                    "Opened Calendar with a new event titled '$cleanTitle'."
                } else {
                    "No Calendar app is available on this device."
                }
            ),
            executedAction = action
        )
    }

    fun openDeviceSettings(section: String): DeviceActionOutcome {
        val normalized = section.trim().lowercase(Locale.US)
        val (settingsAction, label) = when {
            normalized.contains("wi-fi") || normalized.contains("wifi") ->
                Settings.ACTION_WIFI_SETTINGS to "Wi-Fi Settings"
            normalized.contains("bluetooth") ->
                Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth Settings"
            normalized.contains("display") || normalized.contains("brightness") ->
                Settings.ACTION_DISPLAY_SETTINGS to "Display Settings"
            normalized.contains("sound") || normalized.contains("volume") ->
                Settings.ACTION_SOUND_SETTINGS to "Sound Settings"
            normalized.contains("battery") ->
                Settings.ACTION_BATTERY_SAVER_SETTINGS to "Battery Settings"
            normalized.contains("location") ->
                Settings.ACTION_LOCATION_SOURCE_SETTINGS to "Location Settings"
            normalized.contains("notification") ->
                Settings.ACTION_SETTINGS to "Device Settings"
            else ->
                Settings.ACTION_SETTINGS to "Device Settings"
        }

        val intent = Intent(settingsAction).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = launchIntentSafely(intent)
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.SETTINGS,
            title = label,
            subtitle = if (launched) "Opened system settings" else "Settings unavailable",
            succeeded = launched,
            canRelaunch = launched
        )
        if (launched) {
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened" else "unavailable",
                detail = if (launched) "Opened $label." else "Could not open $label."
            ),
            executedAction = action
        )
    }

    fun webSearchOrOpenUrl(queryOrUrl: String): DeviceActionOutcome {
        val clean = queryOrUrl.trim()
        val isUrl = clean.startsWith("http://", ignoreCase = true) ||
            clean.startsWith("https://", ignoreCase = true) ||
            (clean.contains(".") && !clean.contains(" "))
        val targetUrl = if (isUrl) {
            if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) {
                clean
            } else {
                "https://$clean"
            }
        } else {
            "https://www.google.com/search?q=${URLEncoder.encode(clean, "UTF-8")}"
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = launchIntentSafely(intent)
        val action = ExecutedDeviceAction(
            kind = DeviceActionKind.WEB,
            title = if (isUrl) "Opened $clean" else "Web · $clean",
            subtitle = if (launched) "Opened in browser" else "Browser unavailable",
            succeeded = launched,
            canRelaunch = launched
        )
        if (launched) {
            relaunchRegistry[action.id] = { launchIntentSafely(intent) }
        }
        return DeviceActionOutcome(
            toolJson = jsonResult(
                status = if (launched) "opened" else "unavailable",
                detail = if (launched) "Opened '$clean' in the browser." else "No browser app available."
            ),
            executedAction = action
        )
    }

    private fun resolveAppIntent(key: String): Intent? {
        val pm = context.packageManager

        // 1. Direct targeted package lookup for common apps
        val knownPackages = when {
            key.contains("youtube music") -> listOf("com.google.android.apps.youtube.music")
            key.contains("youtube") -> listOf("com.google.android.youtube")
            key.contains("spotify") -> listOf("com.spotify.music")
            key.contains("chrome") -> listOf("com.android.chrome")
            key.contains("maps") -> listOf("com.google.android.apps.maps")
            key.contains("gmail") -> listOf("com.google.android.gm")
            key.contains("calendar") -> listOf("com.google.android.calendar")
            key.contains("clock") || key.contains("alarm") || key.contains("timer") ->
                listOf("com.google.android.deskclock")
            key.contains("calculator") || key.contains("calc") ->
                listOf("com.google.android.calculator")
            key.contains("photos") -> listOf("com.google.android.apps.photos")
            key.contains("messages") || key.contains("sms") ->
                listOf("com.google.android.apps.messaging")
            key.contains("phone") || key.contains("dialer") ->
                listOf("com.google.android.dialer")
            key.contains("contacts") -> listOf("com.google.android.contacts")
            key.contains("keep") || key.contains("notes") -> listOf("com.google.android.keep")
            key.contains("drive") -> listOf("com.google.android.apps.docs")
            key.contains("whatsapp") -> listOf("com.whatsapp")
            key.contains("instagram") -> listOf("com.instagram.android")
            key.contains("twitter") || key == "x" -> listOf("com.twitter.android")
            key.contains("discord") -> listOf("com.discord")
            key.contains("slack") -> listOf("com.slack")
            key.contains("netflix") -> listOf("com.netflix.mediaclient")
            else -> emptyList()
        }

        for (pkg in knownPackages) {
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return launchIntent
            }
        }

        // 2. Standard Android app category intents (zero-permission, works across OEM apps)
        val categoryIntent: Intent? = when {
            key.contains("camera") -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            key.contains("settings") -> Intent(Settings.ACTION_SETTINGS)
            key.contains("browser") || key.contains("chrome") || key.contains("internet") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
            key.contains("calculator") || key.contains("calc") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
            key.contains("calendar") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
            key.contains("contacts") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS)
            key.contains("email") || key.contains("mail") || key.contains("gmail") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL)
            key.contains("gallery") || key.contains("photos") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
            key.contains("maps") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS)
            key.contains("message") || key.contains("sms") || key.contains("text") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
            key.contains("music") || key.contains("spotify") ->
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
            key.contains("phone") || key.contains("dialer") ->
                Intent(Intent.ACTION_DIAL)
            key.contains("clock") || key.contains("alarm") || key.contains("timer") ->
                Intent(AlarmClock.ACTION_SHOW_ALARMS)
            key.contains("youtube") ->
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))
            else -> null
        }

        return categoryIntent?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun launchIntentSafely(intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to launch intent=${intent.action} data=${intent.data}", e)
            false
        }
    }

    private fun jsonResult(status: String, detail: String): JsonObject = JsonObject(
        mapOf(
            "status" to JsonPrimitive(status),
            "detail" to JsonPrimitive(detail)
        )
    )

    private fun formatDuration(totalSeconds: Int): String {
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60
        return buildList {
            if (hours > 0) add("${hours}h")
            if (minutes > 0) add("${minutes}m")
            if (secs > 0 || isEmpty()) add("${secs}s")
        }.joinToString(" ")
    }

    private fun formatClockTime(hour24: Int, minute: Int): String {
        val period = if (hour24 >= 12) "PM" else "AM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, minute, period)
    }
}
