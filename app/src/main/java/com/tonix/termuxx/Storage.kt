package com.tonix.termuxx

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File

object Storage {
    fun granted(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun request(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                activity.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + activity.packageName))
                )
            } catch (e: Exception) {
                activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                77
            )
        }
    }

    /** Termux-style ~/storage shortcuts: shared, downloads, dcim, pictures, music, movies, documents. */
    fun links(home: File) {
        try {
            val dir = File(home, "storage").also { it.mkdirs() }
            val root = Environment.getExternalStorageDirectory().absolutePath
            val map = mapOf(
                "shared" to root, "downloads" to "$root/Download", "dcim" to "$root/DCIM",
                "pictures" to "$root/Pictures", "music" to "$root/Music",
                "movies" to "$root/Movies", "documents" to "$root/Documents"
            )
            for ((name, target) in map) {
                try { android.system.Os.symlink(target, File(dir, name).absolutePath) } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }
}
