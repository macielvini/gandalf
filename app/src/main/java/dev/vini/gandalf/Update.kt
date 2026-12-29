package dev.vini.gandalf

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

const val RELEASE_PAGE = "https://github.com/macielvini/gandalf/releases/latest"

// Compara parte a parte como número; versão em formato inválido nunca é "mais nova".
fun isNewer(latest: String, current: String): Boolean {
    fun parts(v: String) = v.split('.').map { it.toIntOrNull() ?: -1 }
    val new = parts(latest)
    val old = parts(current)
    if (-1 in new || -1 in old) return false
    for (i in 0 until maxOf(new.size, old.size)) {
        val diff = new.getOrElse(i) { 0 }.compareTo(old.getOrElse(i) { 0 })
        if (diff != 0) return diff > 0
    }
    return false
}

// O GitHub redireciona a página para .../tag/vX.Y.Z, então não precisa de API nem de JSON.
// Sem rede, não faz nada.
fun checkUpdate(activity: Activity) = thread {
    val latest = runCatching {
        val connection = URL(RELEASE_PAGE).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.getHeaderField("Location")?.substringAfterLast("/v", "")
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
    val current = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
    if (latest == null || current == null || !isNewer(latest, current)) return@thread
    activity.runOnUiThread {
        if (!activity.isDestroyed) AlertDialog.Builder(activity).setTitle("Versão $latest disponível")
            .setNegativeButton("Agora não", null)
            .setPositiveButton("Baixar") { _, _ ->
                activity.open(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASE_PAGE)))
            }
            .show()
    }
}
