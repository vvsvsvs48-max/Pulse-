package com.example.data.export

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.example.model.PlatformSyncTarget
import com.example.model.WorkoutRecord
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CompanionAppStatus(
    val target: PlatformSyncTarget,
    val isInstalled: Boolean,
    val packageName: String?
)

class WorkoutExporter(private val context: Context) {

    private val appContext = context.applicationContext

    fun buildTcxXml(workout: WorkoutRecord): String {
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startMs = if (workout.startedAtMillis > 0L) workout.startedAtMillis else System.currentTimeMillis()
        val startIso = isoFormatter.format(Date(startMs))
        val sport = workout.resolvedActivityType().tcxSport

        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2">""").append('\n')
        sb.append("  <Activities>\n")
        sb.append("""    <Activity Sport="$sport">""").append('\n')
        sb.append("      <Id>$startIso</Id>\n")
        sb.append("""      <Lap StartTime="$startIso">""").append('\n')
        sb.append("        <TotalTimeSeconds>${workout.durationSeconds}</TotalTimeSeconds>\n")
        sb.append("        <DistanceMeters>${String.format(Locale.US, "%.2f", workout.distanceMeters)}</DistanceMeters>\n")
        sb.append("        <Calories>${workout.calories}</Calories>\n")
        if (workout.avgHeartRate > 0) {
            sb.append("        <AverageHeartRateBpm><Value>${workout.avgHeartRate}</Value></AverageHeartRateBpm>\n")
        }
        if (workout.maxHeartRate > 0) {
            sb.append("        <MaximumHeartRateBpm><Value>${workout.maxHeartRate}</Value></MaximumHeartRateBpm>\n")
        }
        sb.append("        <Intensity>Active</Intensity>\n")
        sb.append("        <TriggerMethod>Manual</TriggerMethod>\n")
        sb.append("        <Track>\n")

        val route = workout.routePoints
        val hrs = workout.hrSamples
        val totalSeconds = workout.durationSeconds.coerceAtLeast(1L)

        when {
            route.isNotEmpty() -> {
                route.forEachIndexed { index, pt ->
                    val tpTime = isoFormatter.format(Date(startMs + pt.sec * 1000L))
                    val hrVal = if (hrs.isNotEmpty()) {
                        val hrIdx = ((index.toDouble() / route.size.toDouble()) * hrs.size).toInt()
                            .coerceIn(0, hrs.lastIndex)
                        hrs[hrIdx]
                    } else if (workout.avgHeartRate > 0) {
                        workout.avgHeartRate
                    } else 0L

                    sb.append("          <Trackpoint>\n")
                    sb.append("            <Time>$tpTime</Time>\n")
                    sb.append("            <Position>\n")
                    sb.append("              <LatitudeDegrees>${pt.lat}</LatitudeDegrees>\n")
                    sb.append("              <LongitudeDegrees>${pt.lng}</LongitudeDegrees>\n")
                    sb.append("            </Position>\n")
                    sb.append("            <AltitudeMeters>${String.format(Locale.US, "%.1f", pt.ele)}</AltitudeMeters>\n")
                    if (hrVal > 0) {
                        sb.append("            <HeartRateBpm><Value>$hrVal</Value></HeartRateBpm>\n")
                    }
                    sb.append("          </Trackpoint>\n")
                }
            }
            hrs.isNotEmpty() -> {
                hrs.forEachIndexed { index, bpm ->
                    val secOffset = (index.toDouble() / hrs.size.coerceAtLeast(1).toDouble() * totalSeconds).toLong()
                    val tpTime = isoFormatter.format(Date(startMs + secOffset * 1000L))
                    sb.append("          <Trackpoint>\n")
                    sb.append("            <Time>$tpTime</Time>\n")
                    if (bpm > 0) {
                        sb.append("            <HeartRateBpm><Value>$bpm</Value></HeartRateBpm>\n")
                    }
                    sb.append("          </Trackpoint>\n")
                }
            }
            else -> {
                sb.append("          <Trackpoint>\n")
                sb.append("            <Time>$startIso</Time>\n")
                if (workout.avgHeartRate > 0) {
                    sb.append("            <HeartRateBpm><Value>${workout.avgHeartRate}</Value></HeartRateBpm>\n")
                }
                sb.append("          </Trackpoint>\n")
            }
        }

        sb.append("        </Track>\n")
        sb.append("      </Lap>\n")
        sb.append("      <Notes>${escapeXml(workout.title)}</Notes>\n")
        sb.append("    </Activity>\n")
        sb.append("  </Activities>\n")
        sb.append("</TrainingCenterDatabase>\n")
        return sb.toString()
    }

    fun buildGpxXml(workout: WorkoutRecord): String {
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val startMs = if (workout.startedAtMillis > 0L) workout.startedAtMillis else System.currentTimeMillis()
        val startIso = isoFormatter.format(Date(startMs))
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append(
            """<gpx version="1.1" creator="PulseTrack" xmlns="http://www.topografix.com/GPX/1/1" """ +
                """xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">"""
        ).append('\n')
        sb.append("  <metadata><name>${escapeXml(workout.title)}</name><time>$startIso</time></metadata>\n")
        sb.append("  <trk>\n")
        sb.append("    <name>${escapeXml(workout.title)}</name>\n")
        sb.append("    <type>${workout.resolvedActivityType().stravaType}</type>\n")
        sb.append("    <trkseg>\n")
        val route = workout.routePoints
        val hrs = workout.hrSamples
        route.forEachIndexed { index, pt ->
            val tpTime = isoFormatter.format(Date(startMs + pt.sec * 1000L))
            val hrVal = if (hrs.isNotEmpty()) {
                val hrIdx = ((index.toDouble() / route.size.toDouble()) * hrs.size).toInt().coerceIn(0, hrs.lastIndex)
                hrs[hrIdx]
            } else workout.avgHeartRate
            sb.append("""      <trkpt lat="${pt.lat}" lon="${pt.lng}">""").append('\n')
            sb.append("        <ele>${String.format(Locale.US, "%.1f", pt.ele)}</ele>\n")
            sb.append("        <time>$tpTime</time>\n")
            if (hrVal > 0) {
                sb.append("        <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>$hrVal</gpxtpx:TrackPointExtension></extensions>\n")
            }
            sb.append("      </trkpt>\n")
        }
        sb.append("    </trkseg>\n")
        sb.append("  </trk>\n")
        sb.append("</gpx>\n")
        return sb.toString()
    }

    fun writeExportFile(workout: WorkoutRecord, format: String): File {
        val dir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        val safeName = workout.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "workout" }
        val ext = if (format.equals("gpx", ignoreCase = true)) "gpx" else "tcx"
        val file = File(dir, "${safeName}_${workout.startedAtMillis}.$ext")
        val content = if (ext == "gpx") buildGpxXml(workout) else buildTcxXml(workout)
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    fun createShareIntent(workout: WorkoutRecord, format: String, targetPackage: String? = null): Intent {
        val file = writeExportFile(workout, format)
        val uri: Uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        val mime = if (format.equals("gpx", ignoreCase = true)) "application/gpx+xml" else "application/vnd.garmin.tcx+xml"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${workout.title} (${format.uppercase(Locale.US)})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!targetPackage.isNullOrBlank() && isPackageInstalled(targetPackage)) {
                setPackage(targetPackage)
            }
        }
        return Intent.createChooser(shareIntent, "Sync ${workout.title} (${format.uppercase(Locale.US)})")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun getCompanionStatuses(): List<CompanionAppStatus> {
        val stravaPkg = firstInstalled(listOf("com.strava"))
        val adidasPkg = firstInstalled(listOf("com.runtastic.android"))
        val boultPkg = firstInstalled(listOf("com.boult.fit", "com.goboult.fit"))
        val boatPkg = firstInstalled(listOf("com.coveiot.android.boatcrest", "boatlifestylein.android.app"))
        val healthConnectInstalled = isHealthConnectAvailable()

        return listOf(
            CompanionAppStatus(PlatformSyncTarget.STRAVA, stravaPkg != null, stravaPkg ?: "com.strava"),
            CompanionAppStatus(PlatformSyncTarget.ADIDAS_RUNNING, adidasPkg != null, adidasPkg ?: "com.runtastic.android"),
            CompanionAppStatus(PlatformSyncTarget.GOBOULT_FIT, boultPkg != null, boultPkg ?: "com.boult.fit"),
            CompanionAppStatus(PlatformSyncTarget.BOAT_CREST, boatPkg != null, boatPkg ?: "com.coveiot.android.boatcrest"),
            CompanionAppStatus(PlatformSyncTarget.HEALTH_CONNECT, healthConnectInstalled, "com.google.android.apps.healthdata")
        )
    }

    fun launchCompanionAppOrStore(context: Context, packageName: String) {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            context.startActivity(launchIntent)
        } else {
            val playIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
            )
            context.startActivity(playIntent)
        }
    }

    fun openHealthConnectSettings(context: Context) {
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            "android.health.connect.action.HEALTH_HOME_SETTINGS"
        } else {
            "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"
        }
        val intent = Intent(action)
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        } else {
            launchCompanionAppOrStore(context, "com.google.android.apps.healthdata")
        }
    }

    private fun firstInstalled(candidates: List<String>): String? =
        candidates.firstOrNull { isPackageInstalled(it) }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun isHealthConnectAvailable(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        return isPackageInstalled("com.google.android.apps.healthdata")
    }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
