package com.edusync.core.designsystem.UIengine

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.edusync.core.designsystem.GlassToast
import java.io.File

/**
 * Shared FileProvider opener for authenticated classroom assignment attachments
 * used by both Student and Faculty modules.
 */
object AttachmentOpener {

    fun openDownloadedFile(
        context: Context,
        bytes: ByteArray,
        filename: String,
        contentType: String
    ) {
        val safeName = filename
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
            .ifBlank { "attachment" }
        val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val target = File(dir, safeName)
        runCatching {
            target.writeBytes(bytes)
        }.onFailure {
            GlassToast.show(context, "Could not save attachment locally")
            return
        }

        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }.getOrElse {
            GlassToast.show(context, "Unable to open file provider")
            return
        }

        val resolvedMime = contentType.ifBlank { "application/octet-stream" }
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(Intent.createChooser(viewIntent, "Open $safeName"))
        } catch (_: ActivityNotFoundException) {
            GlassToast.show(context, "No app installed to open $safeName")
        } catch (_: Exception) {
            GlassToast.show(context, "Could not open $safeName")
        }
    }
}
