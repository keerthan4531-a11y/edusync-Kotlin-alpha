package com.edusync.feature.stage1.writing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage1Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.WritingOutPrompt
import com.edusync.feature.stage1.common.DifficultyPickerBottomSheet
import com.edusync.feature.stage1.common.Stage1AiHarness
import com.edusync.feature.stage1.databinding.FragmentWritingBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class WritingFragment : Fragment() {

    private var _binding: FragmentWritingBinding? = null
    private val binding get() = _binding!!
    private var mode = "in"
    private var currentDifficulty = Stage1Difficulty.MEDIUM
    private var activeOutPrompt: WritingOutPrompt = Stage1Repository.writingOutPrompts.first()
    private var loadGeneration = 0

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

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackWriting)
        binding.tabWriteIn.setOnClickListener { pickDifficulty("in", "Write In") }
        binding.tabWriteAbout.setOnClickListener { pickDifficulty("about", "Write About") }
        binding.tabWriteOut.setOnClickListener { pickDifficulty("out", "Write Out") }

        binding.btnSubmitWriting.setOnClickListener { evaluateWriting() }
        selectMode("in", Stage1Difficulty.MEDIUM)
    }

    private fun pickDifficulty(nextMode: String, title: String) {
        val picker = DifficultyPickerBottomSheet.newInstance(title)
        picker.onSelect = { diff -> selectMode(nextMode, diff) }
        picker.show(parentFragmentManager, "diff_write_$nextMode")
    }

    private fun selectMode(nextMode: String, difficulty: Stage1Difficulty) {
        mode = nextMode
        currentDifficulty = difficulty
        val gen = ++loadGeneration
        listOf(
            binding.tabWriteIn to "in",
            binding.tabWriteAbout to "about",
            binding.tabWriteOut to "out"
        ).forEach { (tab, key) ->
            ThemeManager.applySelectableTab(
                tab = tab,
                selected = key == mode,
                unselectedBgRes = android.R.color.transparent,
                unselectedTextColorRes = com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary
            )
        }

        binding.etWritingInput.text?.clear()
        binding.tvWritingFeedback.visibility = View.GONE
        binding.btnSubmitWriting.isEnabled = false

        when (mode) {
            "in" -> {
                binding.tvWritingPrompt.text = "[${difficulty.label}] Generating AI writing prompt..."
                binding.tvWritingHint.visibility = View.GONE
                binding.writeAboutImageBox.visibility = View.GONE
                viewLifecycleOwner.lifecycleScope.launch {
                    val prompt = Stage1AiHarness.generateWritingPrompt("in", difficulty)
                    if (_binding != null && gen == loadGeneration) {
                        binding.tvWritingPrompt.text = "[${difficulty.label}] $prompt"
                        binding.btnSubmitWriting.isEnabled = true
                    }
                }
            }
            "about" -> {
                binding.tvWritingPrompt.text = "[${difficulty.label}] Generating AI scene prompt..."
                binding.tvWritingHint.visibility = View.GONE
                binding.writeAboutImageBox.visibility = View.VISIBLE
                viewLifecycleOwner.lifecycleScope.launch {
                    val scenario = Stage1AiHarness.generateWritingPrompt("about", difficulty)
                    if (_binding == null || gen != loadGeneration) return@launch
                    binding.tvWritingPrompt.text = "[${difficulty.label}] $scenario"
                    binding.btnSubmitWriting.isEnabled = true
                    binding.btnRegenerateImage.setOnClickListener { generateWriteAboutImage(scenario) }
                    generateWriteAboutImage(scenario)
                }
            }
            "out" -> {
                binding.tvWritingPrompt.text = "[${difficulty.label}] Generating AI paraphrase challenge..."
                binding.tvWritingHint.visibility = View.GONE
                binding.writeAboutImageBox.visibility = View.GONE
                viewLifecycleOwner.lifecycleScope.launch {
                    val prompt = Stage1AiHarness.generateWritingOutPrompt(difficulty)
                    if (_binding == null || gen != loadGeneration) return@launch
                    activeOutPrompt = prompt
                    binding.tvWritingPrompt.text = "[${difficulty.label}] Rewrite without banned words:\n\"${prompt.original}\""
                    binding.tvWritingHint.visibility = View.VISIBLE
                    binding.tvWritingHint.text = "Banned: ${prompt.bannedWords.joinToString(", ")}"
                    binding.btnSubmitWriting.isEnabled = true
                }
            }
        }
    }

    private fun generateWriteAboutImage(scenario: String) {
        if (_binding == null) return
        binding.ivWriteAboutScene.visibility = View.GONE
        binding.tvWriteAboutImageStatus.text = "Generating scene image..."
        viewLifecycleOwner.lifecycleScope.launch {
            val result = AiServiceLocator.gateway.generateImage(
                "Clear, vivid educational illustration for English writing description: $scenario"
            )
            if (_binding == null) return@launch
            if (!result.isConfigured || result.imageUrlOrData.isBlank()) {
                binding.tvWriteAboutImageStatus.text = result.errorMessage.ifBlank { "Image generation failed" }
                return@launch
            }
            val bitmap = decodeImageBitmap(result.imageUrlOrData)
            if (_binding == null) return@launch
            if (bitmap != null) {
                binding.ivWriteAboutScene.setImageBitmap(bitmap)
                binding.ivWriteAboutScene.visibility = View.VISIBLE
                binding.tvWriteAboutImageStatus.text = "Generated via ${result.modelLabel}"
            } else {
                binding.tvWriteAboutImageStatus.text = "Image URL received (${result.modelLabel}): ${result.imageUrlOrData.take(80)}"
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
                                val out = java.io.ByteArrayOutputStream()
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
                trimmed.contains("base64,") -> {
                    Base64.decode(trimmed.substringAfter("base64,"), Base64.DEFAULT)
                }
                !trimmed.startsWith("http://", ignoreCase = true) -> {
                    Base64.decode(trimmed, Base64.DEFAULT)
                }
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

    private fun evaluateWriting() {
        val text = binding.etWritingInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            GlassToast.show(requireContext(), "Write something first")
            return
        }

        if (mode == "out") {
            val prompt = activeOutPrompt
            val wordsCount = text.split(Regex("\\s+")).count { it.isNotBlank() }
            if (wordsCount < 3) {
                GlassToast.show(requireContext(), "Write a complete sentence rewrite first")
                return
            }
            val lower = text.lowercase()
            val violations = prompt.bannedWords.filter { banned ->
                Regex("\\b${Regex.escape(banned.lowercase())}\\b").containsMatchIn(lower)
            }
            binding.tvWritingFeedback.visibility = View.VISIBLE
            if (violations.isNotEmpty()) {
                val hints = violations.joinToString(" | ") { w ->
                    "$w → ${prompt.hints[w.lowercase()]?.joinToString("/") ?: "synonym"}"
                }
                binding.tvWritingFeedback.text = "Contains banned word(s): ${violations.joinToString(", ")}\nTry: $hints"
            } else {
                Stage1Repository.recordStage1Completion(currentDifficulty, 40, 20)
                binding.tvWritingFeedback.text = "Clean rewrite! 0 banned words used. +40 XP & +20 Coins!"
                GlassToast.show(requireContext(), "+40 XP earned!")
            }
            return
        }

        val promptText = binding.tvWritingPrompt.text?.toString().orEmpty()
        binding.tvWritingFeedback.visibility = View.VISIBLE
        binding.tvWritingFeedback.text = "Evaluating grammar & preparing English + தமிழ் feedback..."
        val accentColor = ContextCompat.getColor(requireContext(), com.edusync.core.designsystem.R.color.edusync_accent)
        viewLifecycleOwner.lifecycleScope.launch {
            val feedback = Stage1AiHarness.evaluateWriting(promptText, text)
            if (_binding == null || !isAdded) return@launch
            Stage1Repository.recordStage1Completion(currentDifficulty, 35, 15)
            binding.tvWritingFeedback.text = com.edusync.core.designsystem.MarkdownFormatter.format(
                "$feedback\n\n(+35 XP & +15 Coins earned!)",
                accentColor
            )
            GlassToast.show(requireContext(), "+35 XP earned!")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
