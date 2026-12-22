package com.edusync.core.designsystem.UIengine

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentManager
import com.edusync.core.designsystem.GlassToast
import java.io.File

/**
 * Shared cache-first attachment manager & in-app preview launcher for Student and Faculty.
 * Downloaded or just-uploaded files are cached under `cacheDir/attachments/<fileId>_<safeName>`
 * so neither student nor faculty ever downloads the same attachment twice.
 */
object AttachmentOpener {

    private fun sanitizePart(raw: String, fallback: String): String =
        raw.replace(Regex("""[\\/:*?"<>|\s]+"""), "_")
            .trim('_')
            .take(80)
            .ifBlank { fallback }

    fun attachmentsDir(context: Context): File =
        File(context.cacheDir, "attachments").apply { mkdirs() }

    fun cachedFile(context: Context, fileId: String, filename: String): File {
        val safeId = sanitizePart(fileId, "file")
        val safeName = sanitizePart(filename, "attachment")
        return File(attachmentsDir(context), "${safeId}_${safeName}")
    }

    fun isCached(context: Context, fileId: String, filename: String): Boolean {
        if (fileId.isBlank()) return false
        val f = cachedFile(context, fileId, filename)
        return f.exists() && f.isFile && f.length() > 0L
    }

    fun saveToCache(
        context: Context,
        fileId: String,
        filename: String,
        bytes: ByteArray
    ): File? {
        if (fileId.isBlank() || bytes.isEmpty()) return null
        val target = cachedFile(context, fileId, filename)
        return runCatching {
            target.writeBytes(bytes)
            target
        }.getOrNull()
    }

    fun previewLocalUri(
        fragmentManager: FragmentManager,
        uri: Uri,
        filename: String,
        contentType: String
    ) {
        AttachmentPreviewBottomSheet.newLocalInstance(
            uriString = uri.toString(),
            filename = filename,
            contentType = contentType
        ).show(fragmentManager, "attachment_preview")
    }

    fun previewCachedFile(
        fragmentManager: FragmentManager,
        file: File,
        filename: String,
        contentType: String
    ) {
        AttachmentPreviewBottomSheet.newFileInstance(
            filePath = file.absolutePath,
            filename = filename,
            contentType = contentType
        ).show(fragmentManager, "attachment_preview")
    }

    fun openExternalFile(
        context: Context,
        file: File,
        contentType: String,
        displayName: String = file.name
    ) {
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrElse {
            GlassToast.show(context, "Unable to open file provider")
            return
        }
        openExternalUri(context, uri, contentType, displayName)
    }

    fun openExternalUri(
        context: Context,
        uri: Uri,
        contentType: String,
        displayName: String
    ) {
        val resolvedMime = contentType.ifBlank { "application/octet-stream" }
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(Intent.createChooser(viewIntent, "Open $displayName"))
        } catch (_: ActivityNotFoundException) {
            GlassToast.show(context, "No app installed to open $displayName")
        } catch (_: Exception) {
            GlassToast.show(context, "Could not open $displayName")
        }
    }

    /** Backwards-compatible helper: saves to cache if needed and opens externally. */
    fun openDownloadedFile(
        context: Context,
        bytes: ByteArray,
        filename: String,
        contentType: String
    ) {
        val target = saveToCache(context, filename.hashCode().toString(), filename, bytes) ?: run {
            GlassToast.show(context, "Could not save attachment locally")
            return
        }
        openExternalFile(context, target, contentType, filename)
    }
}
