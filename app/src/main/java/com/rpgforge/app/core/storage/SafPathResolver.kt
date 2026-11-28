package com.rpgforge.app.core.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File
import java.net.URLDecoder

/**
 * Resolves Android Storage Access Framework (SAF) Tree & Document URIs into
 * real local filesystem paths (/storage/emulated/0/... or /storage/<UUID>/...),
 * and handles All-Files storage permission checks on Android 8–15.
 */
object SafPathResolver {

    fun hasFullStorageAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun createAllFilesPermissionIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }

    /**
     * Converts a picked folder Tree URI (from ActivityResultContracts.OpenDocumentTree)
     * into an absolute filesystem path on internal storage or SD card.
     */
    fun resolveTreeUriToPath(treeUri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            resolveExternalDocId(docId)
        }.getOrNull()
    }

    /**
     * Converts a picked file Document URI (from ActivityResultContracts.OpenDocument)
     * into an absolute filesystem path.
     */
    fun resolveDocumentUriToPath(docUri: Uri): String? {
        if (docUri.scheme == "file") return docUri.path
        return runCatching {
            val docId = DocumentsContract.getDocumentId(docUri)
            resolveExternalDocId(docId)
        }.getOrNull() ?: runCatching {
            val decoded = URLDecoder.decode(docUri.toString(), "UTF-8")
            val primaryIdx = decoded.indexOf("primary:")
            if (primaryIdx >= 0) {
                val rel = decoded.substring(primaryIdx + "primary:".length)
                File(Environment.getExternalStorageDirectory(), rel).absolutePath
            } else null
        }.getOrNull()
    }

    private fun resolveExternalDocId(docId: String): String? {
        if (docId.startsWith("raw:")) {
            return docId.removePrefix("raw:")
        }
        val split = docId.split(":", limit = 2)
        if (split.isEmpty()) return null
        val volume = split[0]
        val relPath = split.getOrElse(1) { "" }.trimStart('/')

        val baseDir = when {
            volume.equals("primary", ignoreCase = true) -> Environment.getExternalStorageDirectory()
            volume.equals("home", ignoreCase = true) -> File(Environment.getExternalStorageDirectory(), "Documents")
            else -> File("/storage/$volume")
        }
        return if (relPath.isEmpty()) baseDir.absolutePath else File(baseDir, relPath).absolutePath
    }
}
