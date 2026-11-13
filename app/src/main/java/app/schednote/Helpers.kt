package app.schednote

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

fun openListenerSettings(ctx: Context) {
    ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}

fun openAppInfo(ctx: Context) {
    ctx.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
    )
}

/** Android 13+: shows the system prompt to add the "Remind me" tile to Quick Settings. */
@RequiresApi(33)
fun requestTile(ctx: Context) {
    ctx.getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(ctx, SchedNoteTileService::class.java),
        ctx.getString(R.string.tile_label),
        Icon.createWithResource(ctx, R.drawable.ic_stat_schednote),
        ctx.mainExecutor
    ) { }
}

/** Small cache of other apps' launcher icons. */
object IconCache {
    private val map = HashMap<String, ImageBitmap?>()

    fun get(ctx: Context, pkg: String): ImageBitmap? {
        if (pkg.isBlank()) return null
        synchronized(map) { if (map.containsKey(pkg)) return map[pkg] }
        val bmp = try {
            ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
        } catch (e: Exception) {
            null
        }
        synchronized(map) { map[pkg] = bmp }
        return bmp
    }
}
