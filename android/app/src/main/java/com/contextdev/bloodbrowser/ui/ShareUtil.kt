package com.contextdev.bloodbrowser.ui

import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.contextdev.bloodbrowser.R
import java.io.File

object ShareUtil {
    fun shareText(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share"))
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
    }

    fun saveAndShareFile(context: Context, fileName: String, mimeType: String, bytes: ByteArray): File {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
        file.writeBytes(bytes)
        return file
    }

    fun openFile(context: Context, file: File, mimeType: String) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Open ${file.name}"))
        } catch (e: Exception) {
            Toast.makeText(context, "No app to open ${file.name}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
    }

    fun pinShortcut(context: Context, title: String, url: String) {
        try {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return
            if (!sm.isRequestPinShortcutSupported) {
                Toast.makeText(context, "Home screen shortcuts not supported by launcher", Toast.LENGTH_SHORT).show()
                return
            }
            val launch = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse(url)
            }
            val info = ShortcutInfo.Builder(context, "sc_${url.hashCode()}")
                .setShortLabel(title.ifBlank { url }.take(24))
                .setLongLabel(title.ifBlank { url })
                .setIcon(Icon.createWithResource(context, R.drawable.ic_blood_drop_launcher))
                .setIntent(launch)
                .build()
            val callback = PendingIntent.getBroadcast(
                context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE
            )
            sm.requestPinShortcut(info, callback.intentSender)
        } catch (e: Exception) {
            Toast.makeText(context, "Could not add shortcut: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
