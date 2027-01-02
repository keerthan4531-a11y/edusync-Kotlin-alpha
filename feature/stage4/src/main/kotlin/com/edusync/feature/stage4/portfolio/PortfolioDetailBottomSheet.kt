package com.edusync.feature.stage4.portfolio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.databinding.BottomSheetPortfolioDetailBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Clean dark-glass detail sheet for a single real portfolio build (`StudentProjectItem`).
 * Supports real `Open Link`, `Copy`, `Share`, and two-tap `Remove` actions with zero fake fields.
 */
class PortfolioDetailBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetPortfolioDetailBinding? = null
    private val binding get() = _binding!!

    private var confirmRemoveArmed: Boolean = false
    var onDeleteConfirmed: ((String) -> Unit)? = null

    override fun onStart() {
        super.onStart()
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetPortfolioDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { isAdded && view.isAttachedToWindow }

        val args = requireArguments()
        val id = args.getString(ARG_ID).orEmpty()
        val title = cleanDots(args.getString(ARG_TITLE).orEmpty())
        val techStack = args.getString(ARG_STACK).orEmpty()
        val summary = cleanDots(args.getString(ARG_SUMMARY).orEmpty())
        val projectUrl = args.getString(ARG_URL).orEmpty().trim()
        val kind = classifyUrl(projectUrl)

        binding.tvDetailBuildTitle.text = title

        when (kind) {
            BuildKind.LIVE -> {
                binding.tvDetailBuildStatus.text = "Live"
                binding.tvDetailBuildStatus.setTextColor(Color.parseColor("#22C55E"))
                binding.tvDetailBuildStatus.setBackgroundResource(R.drawable.bg_s4_pill_applied)
                binding.tvDetailBuildStatus.visibility = View.VISIBLE
            }
            BuildKind.GITHUB -> {
                binding.tvDetailBuildStatus.text = "GitHub"
                binding.tvDetailBuildStatus.setTextColor(Color.parseColor("#38BDF8"))
                binding.tvDetailBuildStatus.setBackgroundResource(R.drawable.bg_s4_pill_cyan)
                binding.tvDetailBuildStatus.visibility = View.VISIBLE
            }
            BuildKind.DRAFT -> {
                binding.tvDetailBuildStatus.text = "Draft"
                binding.tvDetailBuildStatus.setTextColor(Color.parseColor("#94A3B8"))
                binding.tvDetailBuildStatus.setBackgroundResource(R.drawable.bg_s4_pill_muted)
                binding.tvDetailBuildStatus.visibility = View.VISIBLE
            }
        }

        val tags = parseStackTags(techStack)
        if (tags.isNotEmpty()) {
            populateTags(binding.detailBuildTagsContainer, tags)
            binding.scrollDetailBuildTags.visibility = View.VISIBLE
        } else {
            binding.scrollDetailBuildTags.visibility = View.GONE
        }

        if (summary.isNotEmpty()) {
            binding.tvDetailBuildSummary.text = summary
            binding.tvDetailBuildSummary.visibility = View.VISIBLE
        } else {
            binding.tvDetailBuildSummary.visibility = View.GONE
        }

        val hasValidUrl = kind != BuildKind.DRAFT
        if (hasValidUrl) {
            binding.tvDetailBuildUrl.text = projectUrl
            binding.detailBuildUrlBox.visibility = View.VISIBLE
            binding.btnDetailOpenBuild.text = if (kind == BuildKind.LIVE) "Live Demo" else "Open Repo"
            binding.btnDetailOpenBuild.visibility = View.VISIBLE

            binding.btnDetailCopyUrl.setOnClickListener {
                Haptics.confirm(it)
                copyUrl(requireContext(), projectUrl)
            }
            binding.btnDetailShareUrl.setOnClickListener {
                Haptics.nav(it, dragging = false)
                shareUrl(requireContext(), title, projectUrl)
            }
            binding.btnDetailOpenBuild.setOnClickListener {
                Haptics.confirm(it)
                openExternalUrl(requireContext(), projectUrl)
            }
        } else {
            binding.detailBuildUrlBox.visibility = View.GONE
            binding.btnDetailOpenBuild.visibility = View.GONE
        }

        binding.btnDetailRemoveBuild.setOnClickListener {
            if (!confirmRemoveArmed) {
                confirmRemoveArmed = true
                Haptics.nav(it, dragging = false)
                binding.btnDetailRemoveBuild.text = "Tap to Remove"
                binding.btnDetailRemoveBuild.setBackgroundResource(R.drawable.bg_s4_mic_live)
            } else {
                Haptics.confirm(it)
                onDeleteConfirmed?.invoke(id)
                dismiss()
            }
        }
    }

    private fun populateTags(container: LinearLayout, tags: List<String>) {
        container.removeAllViews()
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val hPad = (10 * density).toInt()
        val vPad = (4 * density).toInt()
        val gap = (6 * density).toInt()

        tags.forEachIndexed { idx, tag ->
            val pill = TextView(ctx).apply {
                text = tag
                textSize = 11.5f
                maxLines = 1
                gravity = Gravity.CENTER
                typeface = displayFont ?: Typeface.DEFAULT_BOLD
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#38BDF8"))
                setBackgroundResource(R.drawable.bg_s4_pill_cyan)
                setPadding(hPad, vPad, hPad, vPad)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < tags.lastIndex) marginEnd = gap
                }
            }
            container.addView(pill)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    enum class BuildKind { LIVE, GITHUB, DRAFT }

    companion object {
        private const val ARG_ID = "arg_id"
        private const val ARG_TITLE = "arg_title"
        private const val ARG_STACK = "arg_stack"
        private const val ARG_SUMMARY = "arg_summary"
        private const val ARG_URL = "arg_url"

        fun newInstance(
            id: String,
            title: String,
            techStack: String,
            summary: String,
            projectUrl: String
        ) = PortfolioDetailBottomSheet().apply {
            arguments = bundleOf(
                ARG_ID to id,
                ARG_TITLE to title,
                ARG_STACK to techStack,
                ARG_SUMMARY to summary,
                ARG_URL to projectUrl
            )
        }

        fun isValidHttpUrl(raw: String): Boolean {
            val clean = raw.trim()
            if (clean.isEmpty()) return false
            val lower = clean.lowercase()
            if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
            val host = runCatching { Uri.parse(clean).host }.getOrNull()
            return !host.isNullOrBlank() && host.contains('.')
        }

        fun classifyUrl(raw: String): BuildKind {
            if (!isValidHttpUrl(raw)) return BuildKind.DRAFT
            val host = runCatching { Uri.parse(raw.trim()).host?.lowercase().orEmpty() }
                .getOrDefault("")
            return if (host == "github.com" || host == "www.github.com") {
                BuildKind.GITHUB
            } else {
                BuildKind.LIVE
            }
        }

        fun parseStackTags(raw: String): List<String> =
            raw.split(',', ';', '/')
                .map { cleanDots(it) }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }

        fun cleanDots(raw: String): String =
            raw.replace("•", " ")
                .replace("·", " ")
                .replace("●", " ")
                .replace("...", "")
                .replace("…", "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .trimEnd('.')

        fun copyUrl(ctx: Context, url: String) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Build URL", url))
            GlassToast.show(ctx, "Link copied")
        }

        fun shareUrl(ctx: Context, title: String, url: String) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, "$title\n$url")
            }
            runCatching {
                ctx.startActivity(Intent.createChooser(sendIntent, "Share build"))
            }.onFailure {
                GlassToast.show(ctx, "No app available to share")
            }
        }

        fun openExternalUrl(ctx: Context, url: String) {
            if (!isValidHttpUrl(url)) {
                GlassToast.show(ctx, "Invalid URL")
                return
            }
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())))
            }.onFailure {
                GlassToast.show(ctx, "No browser available")
            }
        }
    }
}
