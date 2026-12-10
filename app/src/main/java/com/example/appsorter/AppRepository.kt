package com.example.appsorter

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppInfo(
    val label: String,
    val packageName: String,
    val icon: Drawable,
    val category: String
)

class AppRepository(private val context: Context) {
    suspend fun getInstalledApps(): Map<String, List<AppInfo>> = withContext(Dispatchers.IO) {
        val packageManager = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        
        val resolveInfoList: List<ResolveInfo> =
            packageManager.queryIntentActivities(intent, 0).distinctBy { it.activityInfo.packageName }
        
        val allApps = resolveInfoList.map { resolveInfo ->
            val appInfo = resolveInfo.activityInfo.applicationInfo
            val label = resolveInfo.loadLabel(packageManager).toString()
            val packageName = resolveInfo.activityInfo.packageName
            val folderName = categorizeApp(appInfo.category, label, packageName)

            AppInfo(
                label = label,
                packageName = packageName,
                icon = resolveInfo.loadIcon(packageManager),
                category = folderName
            )
        }.sortedBy { it.label.lowercase() }

        allApps.groupBy { it.category }
    }

    private fun categorizeApp(category: Int, label: String, packageName: String): String {
        when (category) {
            ApplicationInfo.CATEGORY_GAME -> return "Games"
            ApplicationInfo.CATEGORY_SOCIAL -> return "Social"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> return "Work"
            ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_AUDIO -> return "Entertainment"
            ApplicationInfo.CATEGORY_NEWS -> return "News"
            ApplicationInfo.CATEGORY_MAPS -> return "Travel"
            ApplicationInfo.CATEGORY_IMAGE -> return "Photography"
        }

        val appIdentity = "$label $packageName".lowercase()
        val categoryKeywords = listOf(
            "Social" to listOf(
                "social", "messenger", "whatsapp", "telegram", "signal", "instagram",
                "facebook", "tiktok", "snapchat", "discord", "reddit", "x.com"
            ),
            "Entertainment" to listOf(
                "youtube", "netflix", "spotify", "music", "video", "stream", "twitch",
                "podcast", "disney", "primevideo", "hulu"
            ),
            "Photography" to listOf(
                "camera", "photo", "gallery", "image", "picture", "lightroom", "snapseed"
            ),
            "Work" to listOf(
                "productivity", "office", "document", "docs", "sheets", "slides", "drive",
                "calendar", "notes", "mail", "outlook", "teams", "slack", "zoom"
            ),
            "Shopping" to listOf(
                "shop", "shopping", "store", "amazon", "ebay", "etsy", "aliexpress",
                "shopee", "walmart", "retail"
            ),
            "Travel" to listOf(
                "map", "navigation", "transit", "travel", "uber", "lyft", "airline",
                "booking", "trip"
            ),
            "Finance" to listOf(
                "bank", "banking", "finance", "wallet", "payment", "pay", "money",
                "paypal", "cashapp", "venmo", "revolut"
            ),
            "Food" to listOf(
                "food", "restaurant", "recipe", "delivery", "doordash", "ubereats",
                "grubhub", "cook"
            )
        )
        return categoryKeywords.firstOrNull { (_, keywords) ->
            keywords.any(appIdentity::contains)
        }?.first ?: "Utilities"
    }

    fun launchApp(packageName: String) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
        }
    }
}
