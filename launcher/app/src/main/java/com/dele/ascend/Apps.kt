package com.dele.ascend

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** The built-in folders. You can also create your own folders inside the launcher. */
enum class AppGroup(val title: String) {
    MINE("My Builds"), DEV("Dev Tools"), AI("AI Tools"), GOOGLE("Google"), WORK("Work"), LEARN("Learn"),
    SOCIAL("Comms"), FINANCE("Finance"), TRAVEL("Travel"), SHOP("Shopping"), TOOLS("Tools"), FUN("Fun"), OTHER("Other")
}

enum class Mode { WORK, HOME }

data class AppEntry(
    val label: String,
    val packageName: String,
    val activityName: String,
    val folder: String,
    val icon: ImageBitmap,
) {
    val key: String get() = "$packageName/$activityName"
}

const val MAPS_PACKAGE = "com.google.android.apps.maps"

/** Sorts apps into folders automatically. You can override any app by long-pressing it. */
object Categorizer {
    // Checked in order: the first group whose keyword matches wins.
    private val rules: List<Pair<AppGroup, List<String>>> = listOf(
        // Web apps you installed from Chrome (your own builds) land here.
        AppGroup.MINE to listOf("webapk", "com.dele."),
        AppGroup.DEV to listOf("github", "gitlab", "termux", "vscode", "replit", "acode", "pydroid", "postman", "expo", "vercel", "supabase", "figma", "stackoverflow"),
        AppGroup.AI to listOf("claude", "anthropic", "chatgpt", "openai", "copilot", "perplexity", "deepseek", "grok"),
        AppGroup.FINANCE to listOf(
            "bank", "monzo", "revolut", "lemfi", "paypal", "wallet", "moneybox", "trading", "binance",
            "coinbase", "klarna", "barclays", "lloyds", "hsbc", "natwest", "santander", "starling",
            "transferwise", "com.wise", "worldremit", "sendwave", "taptap", "finance"
        ),
        AppGroup.SHOP to listOf(
            "temu", "amazon.mshop", "ebay", "aliexpress", "shein", "vinted", "argos", "com.hm", "tesco",
            "asda", "aldi", "lidl", "shopping", "sainsbury", "morrisons", "justeat", "deliveroo", "ubereats"
        ),
        AppGroup.TRAVEL to listOf(
            "maps", "uber", "bolt", "flix", "trainline", "rail", "booking", "waze", "airbnb", "ryanair",
            "easyjet", "nationalexpress", "skyscanner", "citymapper", "charge", "zap", "volkswagen"
        ),
        AppGroup.WORK to listOf(
            "outlook", "teams", "office", "excel", "powerpoint", "slack", "atlas", "zoom", "linkedin",
            "authenticator", "adobe", "scanner", "pdf", "onedrive", "sharepoint", "indeed", "workday",
            "dropbox", "webex", "wps"
        ),
        AppGroup.LEARN to listOf(
            "duolingo", "coursera", "udemy", "kindle", "books", "khan", "notion", "anki", "audible",
            "skillshare", "edx", "quizlet", "dictionary", "translate", "news", "medium", "theory",
            "driving", "bbc", "cnn"
        ),
        AppGroup.SOCIAL to listOf(
            "whatsapp", "messenger", "facebook", "instagram", "telegram", "signal", "dialer", "phone",
            "contacts", "messag", "mms", "snapchat", "twitter", "threads", "discord", "viber", "skype", "yolla"
        ),
        AppGroup.FUN to listOf(
            "youtube", "netflix", "crunchyroll", "spotify", "game", "music", "prime", "tiktok", "disney",
            "twitch", "anime", "player", "podcast", "steam", "playstation", "xbox", "nintendo", "vlc", "video"
        ),
        AppGroup.TOOLS to listOf(
            "settings", "camera", "clock", "calculator", "files", "gallery", "photos", "weather",
            "browser", "brave", "security", "compass", "recorder", "notes", "torch", "flashlight",
            "vpn", "tunnelbear", "cleaner", "installer", "miui", "xiaomi", "poco", "alexa"
        ),
    )

    fun categorize(pkg: String, label: String, info: ApplicationInfo?): AppGroup {
        val hay = "$pkg $label".lowercase()
        if (rules[0].second.any { hay.contains(it) }) return AppGroup.MINE
        // Everything made by Google goes into the Google folder.
        if (pkg.startsWith("com.google.") || pkg == "com.android.vending" || pkg == "com.android.chrome") return AppGroup.GOOGLE
        for ((group, keys) in rules) if (keys.any { hay.contains(it) }) return group
        return when (info?.category) {
            ApplicationInfo.CATEGORY_GAME,
            ApplicationInfo.CATEGORY_AUDIO,
            ApplicationInfo.CATEGORY_VIDEO -> AppGroup.FUN
            ApplicationInfo.CATEGORY_SOCIAL -> AppGroup.SOCIAL
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppGroup.WORK
            ApplicationInfo.CATEGORY_MAPS -> AppGroup.TRAVEL
            ApplicationInfo.CATEGORY_IMAGE -> AppGroup.TOOLS
            ApplicationInfo.CATEGORY_NEWS -> AppGroup.LEARN
            else -> AppGroup.OTHER
        }
    }
}

class AppRepository(private val context: Context) {

    fun loadApps(look: IconLook, iconPack: String, folderOverride: (String) -> String?): List<AppEntry> {
        val pm = context.packageManager
        val pack: IconSource? = when {
            iconPack == HyperTheme.ICONS_ID -> HyperTheme.loadIcons()
            iconPack.isNotBlank() -> IconPacks.load(context, iconPack)
            else -> null
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val infos = pm.queryIntentActivities(intent, 0)
        val px = (72 * context.resources.displayMetrics.density).toInt()

        val list = infos.asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .mapNotNull { ri ->
                runCatching {
                    val ai = ri.activityInfo
                    val label = ri.loadLabel(pm).toString()
                    val key = "${ai.packageName}/${ai.name}"
                    AppEntry(
                        label = label,
                        packageName = ai.packageName,
                        activityName = ai.name,
                        folder = folderOverride(ai.packageName)
                            ?: Categorizer.categorize(ai.packageName, label, ai.applicationInfo).title,
                        icon = ri.loadIcon(pm).let { original ->
                            IconStyler.render(original, px, key, look, pack?.iconFor(ai.packageName, ai.name, original)).asImageBitmap()
                        },
                    )
                }.getOrNull()
            }
            .distinctBy { it.key }
            .sortedBy { it.label.lowercase() }
            .toList()
        pack?.close()
        return list
    }

    fun launch(app: AppEntry) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.packageName, app.activityName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { context.startActivity(intent) }
    }
}
