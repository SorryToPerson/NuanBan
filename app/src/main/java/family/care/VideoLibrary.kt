package family.care

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Telephony
import android.telecom.TelecomManager
import java.text.Collator
import java.util.Locale

internal data class VideoChoice(val pkg: String, val title: String, val recommended: Boolean = false)
private const val VIDEO_LIST = "swipe_apps"

internal val Context.videoApps: VideoApps
    get() {
        val meta = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA).metaData
        val excluded = setOfNotNull(packageName, getString(R.string.call_target),
            runCatching { getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull(),
            runCatching { Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull())
        return VideoApps(requireNotNull(meta.getString("family.care.videoApp")),
            requireNotNull(meta.getString("family.care.dramaApp")), excluded)
    }

internal fun Context.videoPackages(apps: VideoApps = videoApps): List<String> {
    val prefs = options
    val saved = prefs.getString(VIDEO_LIST, null)
    val result = apps.selection(saved, prefs.getBoolean(SHOW_VIDEO, true),
        prefs.getBoolean(SHOW_DRAMA, false))
    if (saved == null) prefs.edit().putString(VIDEO_LIST, result.joinToString(",")).apply()
    return result
}

internal fun Context.saveVideos(packages: List<String>) {
    val next = videoApps.normalize(packages)
    options.edit().putString(VIDEO_LIST, next.joinToString(",")).apply()
    GuardService.active?.updatePackages(next)
}

private fun launcherQuery() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

internal fun Context.videoIntent(pkg: String): Intent? {
    val launchers = try {
        packageManager.queryIntentActivities(launcherQuery().setPackage(pkg), 0)
    } catch (_: SecurityException) {
        return null
    }
    val activity = launchers.firstOrNull { it.activityInfo.exported && it.activityInfo.packageName == pkg }?.activityInfo
        ?: return null
    return Intent.makeMainActivity(android.content.ComponentName(pkg, activity.name))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}

private fun Context.choice(info: ApplicationInfo, apps: VideoApps): VideoChoice {
    val pkg = info.packageName
    val name = when (pkg) {
        apps.douyin -> "抖音"
        apps.hongguo -> "红果短剧"
        else -> runCatching { info.loadLabel(packageManager).toString().lineSequence().first().trim() }
            .getOrNull().orEmpty().ifEmpty { pkg }
    }
    val video = pkg == apps.douyin || pkg == apps.hongguo || info.category == ApplicationInfo.CATEGORY_VIDEO ||
        listOf("抖音", "红果", "快手", "短剧", "视频", "哔哩哔哩").any { it in name }
    return VideoChoice(pkg, name, video)
}

// Only enumerate the launcher when a family member opens the picker.
internal fun Context.videoCandidates(): List<VideoChoice> {
    val apps = videoApps
    val homes = packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
        .map { it.activityInfo.packageName }.toSet()
    val collator = Collator.getInstance(Locale.CHINA)
    return packageManager.queryIntentActivities(launcherQuery(), 0).asSequence()
        .map { it.activityInfo }
        .filter { it.exported && it.packageName !in homes && apps.allowed(it.packageName) }
        .distinctBy { it.packageName }
        .map { choice(it.applicationInfo, apps) }
        .sortedWith(compareByDescending<VideoChoice> { it.recommended }
            .thenComparator { a, b -> collator.compare(a.title, b.title) })
        .toList()
}

internal fun Context.availableVideos(): List<VideoChoice> {
    val apps = videoApps
    return videoPackages(apps).mapNotNull { pkg ->
        if (videoIntent(pkg) == null) return@mapNotNull null
        try {
            choice(packageManager.getApplicationInfo(pkg, 0), apps)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
}

// Refresh visible screens on install/uninstall, ignoring the intermediate removal during an update.
internal class VideoChanges(private val changed: () -> Unit) : BroadcastReceiver() {
    fun start(context: Context) {
        context.registerReceiver(this, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        if (intent.action == Intent.ACTION_PACKAGE_REMOVED) {
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val current = context.videoPackages()
            if (pkg in current) context.saveVideos(current - pkg)
        }
        changed()
    }
}
