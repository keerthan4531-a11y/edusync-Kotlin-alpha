package com.edusync.feature.student.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AppCacheCleaner
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.voice.EduSyncVoiceController
import com.edusync.core.designsystem.voice.OpenAiFmTtsEngine
import com.edusync.core.designsystem.voice.VoicePreferences
import com.edusync.feature.student.databinding.FragmentAppSettingsBinding
import kotlinx.coroutines.launch

class AppSettingsFragment : Fragment() {

    private var _binding: FragmentAppSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAppSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackAppSettings.visibility = View.GONE
        } else {
            binding.btnBackAppSettings.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )
        PageMotionBlueprint.attachTactileScalePress(binding.rowOpenUi)
        PageMotionBlueprint.attachTactileScalePress(binding.rowClearAppCache)
        PageMotionBlueprint.attachTactileScalePress(binding.rowSelectVoice)
        PageMotionBlueprint.attachTactileScalePress(binding.btnTestVoice)
        binding.rowOpenUi.setOnClickListener {
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace((requireView().parent as ViewGroup).id, UiAppearanceFragment())
                .addToBackStack("ui_appearance")
                .commit()
        }
        binding.rowToggleOpenAiTts.setOnClickListener {
            val ctx = requireContext()
            val next = !VoicePreferences.isOpenAiFmEnabled(ctx)
            VoicePreferences.setOpenAiFmEnabled(ctx, next)
            updateVoiceSummary()
            GlassToast.show(
                ctx,
                if (next) "Natural voice engine enabled" else "Using on-device TTS"
            )
        }
        binding.rowSelectVoice.setOnClickListener {
            val ctx = requireContext()
            val voices = OpenAiFmTtsEngine.SUPPORTED_VOICES
            val current = VoicePreferences.getSelectedVoice(ctx)
            GlassOptionPickerBottomSheet.newInstance(
                title = "Choose Assistant Voice",
                subtitle = "Current: $current • 13 natural OpenAI.fm voices",
                options = voices.map { v -> if (v == current) "$v (Active)" else v }
            ).apply {
                onOptionSelected = { idx, _ ->
                    val chosen = voices.getOrNull(idx)
                    if (chosen != null) {
                        VoicePreferences.setSelectedVoice(ctx, chosen)
                        updateVoiceSummary()
                        GlassToast.show(ctx, "Voice set to $chosen")
                    }
                }
            }.show(parentFragmentManager, "voice_picker")
        }
        binding.rowToggleAutoSpeak.setOnClickListener {
            val ctx = requireContext()
            val next = !VoicePreferences.isAutoSpeakEnabled(ctx)
            VoicePreferences.setAutoSpeakEnabled(ctx, next)
            updateVoiceSummary()
        }
        binding.btnVoiceLanguage.setOnClickListener {
            val ctx = requireContext()
            val langs = listOf("en-IN", "ta-IN", "en-US")
            val labels = listOf("English (India)", "Tamil / Tanglish (ta-IN)", "English (US)")
            GlassOptionPickerBottomSheet.newInstance(
                title = "Voice Language & Accent",
                subtitle = "Optimizes pronunciation for Tamil/Tanglish or English",
                options = labels
            ).apply {
                onOptionSelected = { idx, _ ->
                    val chosen = langs.getOrNull(idx)
                    if (chosen != null) {
                        VoicePreferences.setLanguageSetting(ctx, chosen)
                        updateVoiceSummary()
                    }
                }
            }.show(parentFragmentManager, "voice_lang_picker")
        }
        binding.btnTestVoice.setOnClickListener {
            val ctx = requireContext()
            if (EduSyncVoiceController.isSpeaking.value) {
                EduSyncVoiceController.stop()
                binding.tvVoiceTestStatus.text = "Playback stopped"
            } else {
                val voice = VoicePreferences.getSelectedVoice(ctx)
                val lang = VoicePreferences.getLanguageSetting(ctx)
                val sample = if (lang == "ta-IN") {
                    "Vanakkam! Naan unga EduSync AI assistant. $voice voice ippo super clear-ah irukku!"
                } else {
                    "Hello! I am your EduSync AI assistant using the $voice voice. Everything sounds crisp and ready."
                }
                EduSyncVoiceController.speak(
                    context = ctx,
                    text = sample,
                    voiceOverride = voice,
                    onStatusChanged = { st ->
                        if (_binding != null && isAdded) {
                            binding.tvVoiceTestStatus.text = st
                        }
                    }
                )
            }
        }
        binding.rowClearAppCache.setOnClickListener {
            val ctx = requireContext()
            AppCacheCleaner.clearTemporaryCachesNow(ctx) { freedBytes ->
                if (_binding != null && isAdded) {
                    val kb = freedBytes / 1024
                    GlassToast.show(ctx, "Cleared ${kb} KB disk & memory caches")
                    updateSummary()
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                EduSyncVoiceController.isSpeaking.collect { speaking ->
                    if (_binding != null) {
                        binding.btnTestVoice.text = if (speaking) "Stop Voice" else "Test Voice"
                    }
                }
            }
        }

        updateSummary()
        updateVoiceSummary()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            updateSummary()
            updateVoiceSummary()
        }
    }

    private fun updateVoiceSummary() {
        val ctx = requireContext()
        val voice = VoicePreferences.getSelectedVoice(ctx)
        val openAiOn = VoicePreferences.isOpenAiFmEnabled(ctx)
        val autoSpeak = VoicePreferences.isAutoSpeakEnabled(ctx)
        val lang = VoicePreferences.getLanguageSetting(ctx)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        binding.tvSelectedVoiceSummary.text = "$voice • 13 natural voices"
        binding.btnVoiceLanguage.text = "Lang: $lang"

        binding.tvOpenAiTtsState.text = if (openAiOn) "ON" else "OFF"
        binding.tvOpenAiTtsState.setBackgroundResource(
            if (openAiOn) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill
        )
        binding.tvOpenAiTtsState.setTextColor(if (openAiOn) onInverse else onSurface)

        binding.tvAutoSpeakState.text = if (autoSpeak) "ON" else "OFF"
        binding.tvAutoSpeakState.setBackgroundResource(
            if (autoSpeak) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill
        )
        binding.tvAutoSpeakState.setTextColor(if (autoSpeak) onInverse else onSurface)
    }

    private fun updateSummary() {
        val ctx = requireContext()
        val style = ThemeManager.getUiStyle(ctx).title
        val font = ThemeManager.getFontChoice(ctx).label
        val scale = ThemeManager.getFontScale(ctx).label
        binding.tvCurrentUiSummary.text = "$style • $font • $scale"
        val cacheKb = AppCacheCleaner.measureTemporaryCacheBytes(ctx) / 1024
        binding.tvCacheSizeMeta.text = "Temp disk cache: ${cacheKb} KB • Tap to purge RAM & disk caches"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
