package dev.bunnyloader.game

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

object Eligibility {
    enum class Status(val titleKey: String, val messageKey: String) {
        OK("", ""),
        NOT_INSTALLED("TerrariaRequiredTitle", "TerrariaRequiredDescription"),
    }

    fun check(ctx: Context): Status = if (isInstalled(ctx)) Status.OK else Status.NOT_INSTALLED

    private fun isInstalled(ctx: Context): Boolean = runCatching {
        ctx.packageManager.getPackageInfo(GameInstall.PACKAGE, 0)
    }.isSuccess

    fun openStore(ctx: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${GameInstall.PACKAGE}"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${GameInstall.PACKAGE}"))
        for (intent in listOf(market, web)) {
            try {
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {}
        }
    }
}
