package ch.lirim.jarvisgruja

import android.content.Context
import android.content.Intent

/** Installierte Apps finden und starten. */
object Apps {
    data class AppInfo(val label: String, val pkg: String)

    fun launchables(ctx: Context): List<AppInfo> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { AppInfo(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .filter { it.pkg != ctx.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun list(ctx: Context): String =
        "Aplikacionet e instaluara:\n" + launchables(ctx).joinToString("\n") {
            "${it.label} (${it.pkg})" + if (Safety.blocked(it.pkg)) " – e bllokuar" else ""
        }

    fun versionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "2.0"
    } catch (e: Exception) {
        "2.0"
    }

    fun labelFor(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    /** Paket der zuletzt geöffneten App. */
    @Volatile var lastOpened: String = ""
        private set

    fun open(ctx: Context, name: String, popup: Boolean = false): String {
        val q = name.trim().lowercase()
        val apps = launchables(ctx)
        val m = apps.firstOrNull { it.pkg.equals(name.trim(), ignoreCase = true) }
            ?: apps.firstOrNull { it.label.lowercase() == q }
            ?: apps.firstOrNull { it.label.lowercase().startsWith(q) }
            ?: apps.firstOrNull { it.label.lowercase().contains(q) }
            ?: apps.firstOrNull { it.pkg.lowercase().contains(q.replace(" ", "")) }
            ?: return "Gabim: aplikacioni '$name' nuk u gjet. Përdor apps_auflisten për të parë emrin e saktë."
        if (Safety.blocked(m.pkg)) return Safety.reason(m.label)
        val intent = ctx.packageManager.getLaunchIntentForPackage(m.pkg)
            ?: return "Gabim: aplikacioni ${m.label} nuk mund të hapet."
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        lastOpened = m.pkg
        Popup.start(ctx, intent, popup && m.pkg != Popup.CLAUDE)
        return "Aplikacioni ${m.label} u hap."
    }
}
