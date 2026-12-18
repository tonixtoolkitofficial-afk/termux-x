package com.tonix.termuxx

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File

object Storage {
    fun granted(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun request(activity: Activity) {
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
            77
        )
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
