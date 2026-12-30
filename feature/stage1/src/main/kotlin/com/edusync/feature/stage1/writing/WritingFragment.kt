package com.edusync.feature.stage1.writing

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.WritingOutPrompt
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.databinding.FragmentWritingBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Step 3 of Stage 1 Writing: clean Prompt Preview screen with shimmer skeleton,
 * stripped difficulty bracket prefixes, preserved Write About scene image generation,
 * and prominent "Ready ›" handoff to the dedicated Write Response editor.
 */
class WritingFragment : Fragment() {

    private var _binding: FragmentWritingBinding? = null
    private val binding get() = _binding!!

    private var mode: String = MODE_IN
    private var difficulty: Stage1Difficulty = Stage1Difficulty.MEDIUM
    private var exerciseNumber: Int = 1
    private var loadGeneration: Int = 0
    private var loadJob: Job? = null
    private var imageJob: Job? = null
    private val shimmerAnimators = mutableListOf<ObjectAnimator>()

    private var loadedPromptText: String = ""
    private var loadedOutPrompt: WritingOutPrompt? = null
    private var loadedSceneBitmap: Bitmap? = null
    private var hasLoaded: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWritingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        mode = arguments?.getString(ARG_MODE) ?: MODE_IN
        val diffName = arguments?.getString(ARG_DIFF) ?: Stage1Difficulty.MEDIUM.name
        difficulty = runCatching { Stage1Difficulty.valueOf(diffName) }.getOrDefault(Stage1Difficulty.MEDIUM)

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackWriting.visibility = View.GONE
        } else {
            binding.btnBackWriting.visibility = View.VISIBLE
            binding.btnBackWriting.setOnClickListener {
                Haptics.nav(it, dragging = false)
                parentFragmentManager.popBackStack()
            }
        }

        binding.tvWriteLevelPill.text = difficultyLabel(difficulty)
        val modeIconRes = when (mode) {
            MODE_OUT -> com.edusync.feature.stage1.R.drawable.ic_read_normal_3d
            MODE_ABOUT -> com.edusync.feature.stage1.R.drawable.ic_read_easy_3d
            else -> com.edusync.feature.stage1.R.drawable.ic_listen_fill_3d
        }
        binding.ivWriteModeIcon.setImageResource(modeIconRes)
        com.edusync.feature.stage1.common.DifficultyPickerBottomSheet.styleDifficultyIcons(
            binding.ivWriteModeIcon
        )
        PageMotionBlueprint.attachTactileScalePress(binding.btnWriteReady)
        PageMotionBlueprint.attachTactileScalePress(binding.btnRetryWritePrompt)

        binding.btnRetryWritePrompt.setOnClickListener {
            Haptics.confirm(it)
            startGeneration(isFreshRegen = exerciseNumber > 1)
        }

        binding.btnWriteReady.setOnClickListener {
            if (!hasLoaded || loadedPromptText.isBlank()) return@setOnClickListener
            Haptics.confirm(it)
            WritingSessionBridge.mode = mode
            WritingSessionBridge.difficulty = difficulty
            WritingSessionBridge.cleanPrompt = loadedPromptText
            WritingSessionBridge.outPrompt = loadedOutPrompt
            WritingSessionBridge.sceneBitmap = loadedSceneBitmap
            val containerId = (requireView().parent as ViewGroup).id
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace(containerId, WritingEditorFragment.newInstance(mode, difficulty))
                .addToBackStack("writing_editor")
                .commit()
        }

        parentFragmentManager.setFragmentResultListener(RESULT_NEW_EXERCISE, viewLifecycleOwner) { _, _ ->
            exerciseNumber += 1
            startGeneration(isFreshRegen = true)
        }

        if (hasLoaded && loadedPromptText.isNotBlank()) {
            renderLoadedPrompt()
        } else {
            startGeneration(isFreshRegen = false)
        }
    }

    private fun startGeneration(isFreshRegen: Boolean) {
        loadJob?.cancel()
        imageJob?.cancel()
        val gen = ++loadGeneration

        hasLoaded = false
        loadedPromptText = ""
        loadedOutPrompt = null
        loadedSceneBitmap = null

        val levelName = difficultyLabel(difficulty)
        val modeName = modeTitle(mode)

        binding.tvWriteExerciseBadge.text = "Exercise $exerciseNumber"
        binding.btnWriteReady.visibility = View.GONE
        binding.writePromptReadyGroup.visibility = View.GONE
        binding.writeErrorGroup.visibility = View.GONE
        binding.writeGeneratingGroup.visibility = View.VISIBLE
        binding.tvWriteGenTitle.text = if (isFreshRegen) {
            "Generating new $levelName prompt..."
        } else {
            "Generating $levelName prompt..."
        }
        binding.tvWriteGenHelper.text = if (isFreshRegen) {
            "Previous answer cleared. Preparing a fresh topic."
        } else {
            "Preparing your $modeName topic. Please wait."
        }

        binding.scrollWritingPrompt.post { _binding?.scrollWritingPrompt?.scrollTo(0, 0) }
        startShimmer()

        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                when (mode) {
                    MODE_IN -> {
                        val raw = Stage1AiHarness.generateWritingPrompt("in", difficulty)
                        if (!isActiveGen(gen)) return@launch
                        loadedPromptText = stripBracketDifficultyPrefix(raw)
                    }
                    MODE_OUT -> {
                        val outItem = Stage1AiHarness.generateWritingOutPrompt(difficulty)
                        if (!isActiveGen(gen)) return@launch
                        loadedOutPrompt = outItem
                        loadedPromptText = "Rewrite this sentence without using the banned words:\n\"${stripBracketDifficultyPrefix(outItem.original)}\""
                    }
                    MODE_ABOUT -> {
                        val scenario = Stage1AiHarness.generateWritingPrompt("about", difficulty)
                        if (!isActiveGen(gen)) return@launch
                        val cleanScenario = stripBracketDifficultyPrefix(scenario)
                        loadedPromptText = cleanScenario
                    }
                }
                stopShimmer()
                hasLoaded = true
                renderLoadedPrompt()
                if (mode == MODE_ABOUT) {
                    generateSceneImage(loadedPromptText, gen)
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Cancelled cleanly
            } catch (_: Throwable) {
                if (isActiveGen(gen)) {
                    stopShimmer()
                    binding.writeGeneratingGroup.visibility = View.GONE
                    binding.writePromptReadyGroup.visibility = View.GONE
                    binding.btnWriteReady.visibility = View.GONE
                    binding.writeErrorGroup.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun renderLoadedPrompt() {
        val b = _binding ?: return
        val ctx = context ?: return
        b.writeGeneratingGroup.visibility = View.GONE
        b.writeErrorGroup.visibility = View.GONE

        val promptColor = if (ThemeManager.isDarkMode(ctx)) {
            android.graphics.Color.parseColor("#E2E8F0")
        } else {
            ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        }
        b.tvWritingPrompt.setTextColor(promptColor)
        b.tvWritingPrompt.text = loadedPromptText

        val outItem = loadedOutPrompt
        if (mode == MODE_OUT && outItem != null) {
            b.tvWritingHint.visibility = View.VISIBLE
            b.tvWritingHint.text = "Banned words: ${outItem.bannedWords.joinToString("  •  ")}"
        } else {
            b.tvWritingHint.visibility = View.GONE
        }

        if (mode == MODE_ABOUT) {
            b.writeAboutImageBox.visibility = View.VISIBLE
            val bmp = loadedSceneBitmap
            if (bmp != null) {
                b.ivWriteAboutScene.setImageBitmap(bmp)
                b.ivWriteAboutScene.visibility = View.VISIBLE
                b.tvWriteAboutImageStatus.text = "Scene ready"
            }
            b.btnRegenerateImage.setOnClickListener {
                Haptics.nav(it, dragging = false)
                generateSceneImage(loadedPromptText, loadGeneration)
            }
        } else {
            b.writeAboutImageBox.visibility = View.GONE
        }

        b.writePromptReadyGroup.alpha = 0f
        b.writePromptReadyGroup.visibility = View.VISIBLE
        b.writePromptReadyGroup.animate().alpha(1f).setDuration(240L).start()

        b.btnWriteReady.alpha = 0f
        b.btnWriteReady.visibility = View.VISIBLE
        b.btnWriteReady.animate().alpha(1f).setDuration(260L).start()
    }

    private fun generateSceneImage(scenario: String, gen: Int) {
        val b = _binding ?: return
        imageJob?.cancel()
        b.ivWriteAboutScene.visibility = View.GONE
        b.tvWriteAboutImageStatus.text = "Generating scene image..."
        imageJob = viewLifecycleOwner.lifecycleScope.launch {
            val result = AiServiceLocator.gateway.generateImage(
                "Clear, vivid educational illustration for English writing description: $scenario"
            )
            if (!isActiveGen(gen)) return@launch
            if (!result.isConfigured || result.imageUrlOrData.isBlank()) {
                binding.tvWriteAboutImageStatus.text = "Scene image optional — describe the prompt above"
                return@launch
            }
            val bitmap = decodeImageBitmap(result.imageUrlOrData)
            if (!isActiveGen(gen)) return@launch
            if (bitmap != null) {
                loadedSceneBitmap = bitmap
                binding.ivWriteAboutScene.setImageBitmap(bitmap)
                binding.ivWriteAboutScene.visibility = View.VISIBLE
                binding.tvWriteAboutImageStatus.text = "Generated via ${result.modelLabel}"
            } else {
                binding.tvWriteAboutImageStatus.text = "Scene image optional — describe the prompt above"
            }
        }
    }

    private suspend fun decodeImageBitmap(raw: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val trimmed = raw.trim()
            val bytes: ByteArray? = when {
                trimmed.startsWith("https://", ignoreCase = true) -> {
                    val conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 12_000
                        readTimeout = 12_000
                        instanceFollowRedirects = true
                    }
                    try {
                        if (conn.responseCode in 200..299) {
                            conn.inputStream.use { input ->
                                val out = ByteArrayOutputStream()
                                val buf = ByteArray(8192)
                                var total = 0
                                while (true) {
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    total += read
                                    if (total > 6 * 1024 * 1024) return@withContext null
                                    out.write(buf, 0, read)
                                }
                                out.toByteArray()
                            }
                        } else null
                    } finally {
                        conn.disconnect()
                    }
                }
                trimmed.contains("base64,") -> Base64.decode(trimmed.substringAfter("base64,"), Base64.DEFAULT)
                !trimmed.startsWith("http://", ignoreCase = true) -> Base64.decode(trimmed, Base64.DEFAULT)
                else -> null
            }
            if (bytes == null || bytes.isEmpty()) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1024 || bounds.outHeight / sampleSize > 1024) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        }
    }

    private fun isActiveGen(gen: Int): Boolean =
        _binding != null && isAdded && gen == loadGeneration

    private fun startShimmer() {
        stopShimmer()
        val container = binding.writeShimmerLines
        for (i in 0 until container.childCount) {
            val line = container.getChildAt(i)
            val anim = ObjectAnimator.ofFloat(line, View.ALPHA, 0.30f, 0.85f).apply {
                duration = 900L
                startDelay = (i * 75L)
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
            shimmerAnimators.add(anim)
        }
    }

    private fun stopShimmer() {
        shimmerAnimators.forEach { it.cancel() }
        shimmerAnimators.clear()
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        imageJob?.cancel()
        stopShimmer()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_MODE = "arg_write_mode"
        const val ARG_DIFF = "arg_write_diff"
        const val RESULT_NEW_EXERCISE = "writing_new_exercise"
        const val MODE_IN = "in"
        const val MODE_OUT = "out"
        const val MODE_ABOUT = "about"

        private val DIFF_PREFIX_REGEX = Regex("^\\s*\\[(easy|medium|normal|hard)\\]\\s*", RegexOption.IGNORE_CASE)

        fun stripBracketDifficultyPrefix(raw: String): String =
            raw.replace(DIFF_PREFIX_REGEX, "").trim()

        fun difficultyLabel(difficulty: Stage1Difficulty): String = when (difficulty) {
            Stage1Difficulty.EASY -> "Easy"
            Stage1Difficulty.MEDIUM -> "Normal"
            Stage1Difficulty.HARD -> "Hard"
        }

        fun modeTitle(mode: String): String = when (mode) {
            MODE_OUT -> "Write Out"
            MODE_ABOUT -> "Write About"
            else -> "Write In"
        }

        fun newInstance(mode: String, difficulty: Stage1Difficulty) = WritingFragment().apply {
            arguments = bundleOf(
                ARG_MODE to mode,
                ARG_DIFF to difficulty.name
            )
        }
    }
}
