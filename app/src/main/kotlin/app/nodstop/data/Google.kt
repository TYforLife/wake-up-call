package app.nodstop.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.nodstop.BuildConfig
import java.security.MessageDigest

/**
 * Google Maps Platform's web services from the phone (PLAN Run 16): the app's own Maps key (the `MAPS_API_KEY`
 * secret at build time, never in the repo), with the headers that let an Android-restricted key through:
 * this app's package and the SHA-1 of the certificate it was signed with. Null without a key (a build without the
 * secret), and then every Google call is skipped for what was there before.
 */
object Google {
    @Volatile private var cached: Map<String, String>? = null

    fun headers(ctx: Context): Map<String, String>? = cached ?: read(ctx)?.also { cached = it }

    /** Android 13 and later only (the owner's phone): older ones keep OpenStreetMap's walks. */
    private fun read(ctx: Context): Map<String, String>? {
        val key = BuildConfig.MAPS_API_KEY.takeIf { it.isNotBlank() } ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        val cert = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        return mapOf(
            "X-Goog-Api-Key" to key,
            "X-Android-Package" to ctx.packageName,
            "X-Android-Cert" to sha1(cert.toByteArray()),
        )
    }

    /** The certificate's SHA-1 as Google's console shows it, without the colons. */
    internal fun sha1(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02X".format(it) }
}
