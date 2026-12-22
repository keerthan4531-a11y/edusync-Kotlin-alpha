package com.edusync.core.designsystem.UIengine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Zero-dependency Google Classroom-style in-app document viewer for Student & Faculty.
 * Supports PDF (native PdfRenderer), Images (sampled low-RAM decode), and Text/Code/CSV inline,
 * with a 1-tap "Open externally" action for DOCX/PPTX/ZIP or preferred viewer apps.
 */
class AttachmentPreviewBottomSheet : BottomSheetDialogFragment() {

    private val bitmapsToRecycle = mutableListOf<Bitmap>()
    private var pdfRenderer: PdfRenderer? = null
    private var pdfDescriptor: ParcelFileDescriptor? = null

    override fun onStart() {
        super.onStart()
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
        (dialog as? BottomSheetDialog)?.findViewById<View>(
            com.google.android.material.R.id.design_bottom_sheet
        )?.let { sheet ->
            val maxH = (resources.displayMetrics.heightPixels * 0.90f).toInt()
            sheet.layoutParams = sheet.layoutParams.apply { height = maxH }
            BottomSheetBehavior.from(sheet).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * d).toInt() }
        val onSurface = ContextCompat.getColor(ctx, R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, R.color.mobile_color_on_surface_secondary)
        val accent = ContextCompat.getColor(ctx, R.color.edusync_accent)

        val filename = arguments?.getString(ARG_FILENAME).orEmpty().ifBlank { "Document" }
        val mime = arguments?.getString(ARG_MIME).orEmpty().ifBlank { "application/octet-stream" }
        val localUriStr = arguments?.getString(ARG_URI)
        val filePath = arguments?.getString(ARG_PATH)
        val isLocalUri = !localUriStr.isNullOrBlank()

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_glass_card)
            setPadding(dp(16), dp(12), dp(16), dp(16))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Grab handle
        root.addView(View(ctx).apply {
            setBackgroundResource(R.drawable.bg_glass_pill)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            }
        })

        // Header row: badge + title + external + close
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        val titleCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        titleCol.addView(TextView(ctx).apply {
            text = if (isLocalUri) "LOCAL PREVIEW • ZERO DOWNLOAD" else "CACHED IN-APP VIEWER"
            textSize = 9.5f
            letterSpacing = 0.08f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
        })
        titleCol.addView(TextView(ctx).apply {
            text = filename
            textSize = 15.5f
            maxLines = 2
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
        })

        val btnExternal = TextView(ctx).apply {
            text = "Open App"
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            setBackgroundResource(R.drawable.bg_accent_soft_pill)
            foreground = ContextCompat.getDrawable(ctx, R.drawable.glass_press)
            setPadding(dp(11), dp(7), dp(11), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                if (isLocalUri) {
                    AttachmentOpener.openExternalUri(ctx, Uri.parse(localUriStr), mime, filename)
                } else if (!filePath.isNullOrBlank()) {
                    AttachmentOpener.openExternalFile(ctx, File(filePath), mime, filename)
                }
            }
        }

        val btnClose = TextView(ctx).apply {
            text = "✕"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
            setBackgroundResource(R.drawable.bg_glass_pill)
            foreground = ContextCompat.getDrawable(ctx, R.drawable.glass_press)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                dismiss()
            }
        }

        header.addView(titleCol)
        header.addView(btnExternal)
        header.addView(btnClose)
        root.addView(header)

        // Loading indicator while rendering PDF/image/text
        val loadingRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(24))
        }
        loadingRow.addView(ProgressBar(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(10) }
        })
        loadingRow.addView(TextView(ctx).apply {
            text = "Rendering preview..."
            textSize = 13f
            setTextColor(secondary)
        })
        root.addView(loadingRow)

        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            visibility = View.GONE
        }
        val contentHost = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(16))
        }
        scroll.addView(contentHost)
        root.addView(scroll)

        viewLifecycleOwner.lifecycleScope.launch {
            val lowerName = filename.lowercase(Locale.US)
            val lowerMime = mime.lowercase(Locale.US)
            val isPdf = lowerMime.contains("pdf") || lowerName.endsWith(".pdf")
            val isImage = lowerMime.startsWith("image/") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".jpg") ||
                lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp")
            val isText = lowerMime.startsWith("text/") ||
                listOf(".txt", ".csv", ".md", ".json", ".kt", ".java", ".py", ".c", ".cpp", ".js", ".xml", ".html")
                    .any { lowerName.endsWith(it) }

            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    when {
                        isPdf -> renderPdfPages(ctx, localUriStr, filePath)
                        isImage -> loadSampledImage(ctx, localUriStr, filePath)
                        isText -> loadTextPreview(ctx, localUriStr, filePath)
                        else -> PreviewResult.Unsupported
                    }
                }.getOrElse { PreviewResult.Error(it.message ?: "Unable to render preview") }
            }

            if (!isAdded || view == null) return@launch
            loadingRow.visibility = View.GONE
            scroll.visibility = View.VISIBLE
            contentHost.removeAllViews()

            when (loaded) {
                is PreviewResult.PdfPages -> {
                    val total = loaded.totalPages
                    contentHost.addView(TextView(ctx).apply {
                        text = if (total > loaded.pages.size) {
                            "Showing first ${loaded.pages.size} of $total pages (tap 'Open App' for full PDF)"
                        } else {
                            "$total ${if (total == 1) "page" else "pages"}"
                        }
                        textSize = 11.5f
                        setTextColor(secondary)
                        setPadding(0, 0, 0, dp(8))
                    })
                    loaded.pages.forEachIndexed { idx, bmp ->
                        bitmapsToRecycle.add(bmp)
                        contentHost.addView(TextView(ctx).apply {
                            text = "Page ${idx + 1} / $total"
                            textSize = 10.5f
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(secondary)
                            setPadding(0, dp(6), 0, dp(4))
                        })
                        contentHost.addView(ImageView(ctx).apply {
                            setImageBitmap(bmp)
                            setBackgroundColor(Color.WHITE)
                            adjustViewBounds = true
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(10) }
                        })
                    }
                }
                is PreviewResult.Image -> {
                    bitmapsToRecycle.add(loaded.bitmap)
                    val img = ImageView(ctx).apply {
                        setImageBitmap(loaded.bitmap)
                        adjustViewBounds = true
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                    }
                    var zoomed = false
                    img.setOnClickListener {
                        zoomed = !zoomed
                        val scale = if (zoomed) 1.75f else 1f
                        img.animate().scaleX(scale).scaleY(scale).setDuration(180L).start()
                    }
                    contentHost.addView(TextView(ctx).apply {
                        text = "Tap image to zoom in/out"
                        textSize = 11f
                        setTextColor(secondary)
                        setPadding(0, 0, 0, dp(8))
                    })
                    contentHost.addView(img)
                }
                is PreviewResult.TextContent -> {
                    contentHost.addView(TextView(ctx).apply {
                        text = loaded.text
                        textSize = 12.5f
                        typeface = Typeface.MONOSPACE
                        setTextColor(onSurface)
                        setBackgroundResource(R.drawable.bg_neu_inset)
                        setPadding(dp(12), dp(12), dp(12), dp(12))
                        setTextIsSelectable(true)
                    })
                }
                is PreviewResult.Unsupported -> {
                    contentHost.addView(TextView(ctx).apply {
                        text = "$filename\nType: $mime\n\nThis file format opens best in a dedicated viewer app. Tap 'Open App' above to view it without re-downloading."
                        textSize = 13.5f
                        setLineSpacing(0f, 1.25f)
                        setTextColor(onSurface)
                        setBackgroundResource(R.drawable.bg_neu_inset)
                        setPadding(dp(16), dp(16), dp(16), dp(16))
                    })
                }
                is PreviewResult.Error -> {
                    GlassToast.show(ctx, loaded.message)
                    contentHost.addView(TextView(ctx).apply {
                        text = "Could not render inline preview.\nTap 'Open App' above to view with another app."
                        textSize = 13f
                        setTextColor(secondary)
                        setPadding(dp(8), dp(16), dp(8), dp(16))
                    })
                }
            }
        }

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { isAdded && view.isAttachedToWindow }
    }

    private sealed class PreviewResult {
        data class PdfPages(val pages: List<Bitmap>, val totalPages: Int) : PreviewResult()
        data class Image(val bitmap: Bitmap) : PreviewResult()
        data class TextContent(val text: String) : PreviewResult()
        data object Unsupported : PreviewResult()
        data class Error(val message: String) : PreviewResult()
    }

    private fun openPfd(ctx: android.content.Context, uriStr: String?, path: String?): ParcelFileDescriptor? =
        if (!uriStr.isNullOrBlank()) {
            ctx.contentResolver.openFileDescriptor(Uri.parse(uriStr), "r")
        } else if (!path.isNullOrBlank()) {
            ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
        } else null

    private fun renderPdfPages(ctx: android.content.Context, uriStr: String?, path: String?): PreviewResult {
        val pfd = openPfd(ctx, uriStr, path) ?: return PreviewResult.Error("Cannot open PDF")
        pdfDescriptor = pfd
        val renderer = PdfRenderer(pfd)
        pdfRenderer = renderer
        val total = renderer.pageCount
        val maxPages = total.coerceAtMost(8) // Keep 2GB RAM devices fast & smooth
        val targetW = ctx.resources.displayMetrics.widthPixels.coerceIn(720, 1440)
        val pages = ArrayList<Bitmap>(maxPages)
        for (i in 0 until maxPages) {
            val page = renderer.openPage(i)
            val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
            val bmpW = targetW
            val bmpH = (bmpW * aspect).toInt().coerceIn(200, 2200)
            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            pages.add(bmp)
        }
        return PreviewResult.PdfPages(pages, total)
    }

    private fun loadSampledImage(ctx: android.content.Context, uriStr: String?, path: String?): PreviewResult {
        fun openStream() = if (!uriStr.isNullOrBlank()) {
            ctx.contentResolver.openInputStream(Uri.parse(uriStr))
        } else if (!path.isNullOrBlank()) {
            File(path).inputStream()
        } else null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = openStream()?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return PreviewResult.Error("Cannot decode image")
        return PreviewResult.Image(bmp)
    }

    private fun loadTextPreview(ctx: android.content.Context, uriStr: String?, path: String?): PreviewResult {
        val stream = if (!uriStr.isNullOrBlank()) {
            ctx.contentResolver.openInputStream(Uri.parse(uriStr))
        } else if (!path.isNullOrBlank()) {
            File(path).inputStream()
        } else null
        val bytes = stream?.use { inp ->
            val buf = ByteArray(200 * 1024)
            val n = inp.read(buf)
            if (n > 0) buf.copyOf(n) else ByteArray(0)
        } ?: return PreviewResult.Error("Cannot read text file")
        return PreviewResult.TextContent(String(bytes, Charsets.UTF_8))
    }

    override fun onDestroyView() {
        runCatching { pdfRenderer?.close() }
        runCatching { pdfDescriptor?.close() }
        pdfRenderer = null
        pdfDescriptor = null
        bitmapsToRecycle.forEach { if (!it.isRecycled) it.recycle() }
        bitmapsToRecycle.clear()
        super.onDestroyView()
    }

    companion object {
        private const val ARG_URI = "arg_uri"
        private const val ARG_PATH = "arg_path"
        private const val ARG_FILENAME = "arg_filename"
        private const val ARG_MIME = "arg_mime"

        fun newLocalInstance(uriString: String, filename: String, contentType: String) =
            AttachmentPreviewBottomSheet().apply {
                arguments = bundleOf(
                    ARG_URI to uriString,
                    ARG_FILENAME to filename,
                    ARG_MIME to contentType
                )
            }

        fun newFileInstance(filePath: String, filename: String, contentType: String) =
            AttachmentPreviewBottomSheet().apply {
                arguments = bundleOf(
                    ARG_PATH to filePath,
                    ARG_FILENAME to filename,
                    ARG_MIME to contentType
                )
            }
    }
}
