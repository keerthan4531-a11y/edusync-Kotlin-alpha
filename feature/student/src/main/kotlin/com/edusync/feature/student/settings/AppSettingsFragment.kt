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
import com.edusync.core.designsystem.UIengine.AppCacheCleaner
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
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
        PageMotionBlueprint.attachTactileScalePress(binding.rowClearAppCache)
        PageMotionBlueprint.attachTactileScalePress(binding.rowSelectVoice)
        PageMotionBlueprint.attachTactileScalePress(binding.btnTestVoice)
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
        binding.btnLangTamil.setOnClickListener {
            VoicePreferences.setLanguageSetting(requireContext(), VoicePreferences.LANG_TAMIL)
            updateVoiceSummary()
            GlassToast.show(requireContext(), "Language set to தமிழ் (ta-IN)")
        }
        binding.btnLangEnglish.setOnClickListener {
            VoicePreferences.setLanguageSetting(requireContext(), VoicePreferences.LANG_ENGLISH)
            updateVoiceSummary()
            GlassToast.show(requireContext(), "Language set to English (en-IN)")
        }
        binding.btnLangAuto.setOnClickListener {
            VoicePreferences.setLanguageSetting(requireContext(), VoicePreferences.LANG_AUTO)
            updateVoiceSummary()
            GlassToast.show(requireContext(), "Language set to Auto")
        }
        binding.rowSelectSttEngine.setOnClickListener {
            val ctx = requireContext()
            val engines = VoicePreferences.SUPPORTED_STT_ENGINES
            val current = VoicePreferences.getSttEngine(ctx)
            GlassOptionPickerBottomSheet.newInstance(
                title = "Choose STT Engine",
                subtitle = "Active: ${VoicePreferences.getActiveSttProviderLabel(ctx)}",
                options = engines.map { (id, label) ->
                    if (id == current) "$label (Selected)" else label
                }
            ).apply {
                onOptionSelected = { idx, _ ->
                    val chosen = engines.getOrNull(idx)
                    if (chosen != null) {
                        VoicePreferences.setSttEngine(ctx, chosen.first)
                        updateVoiceSummary()
                        GlassToast.show(ctx, "STT engine: ${chosen.second}")
                    }
                }
            }.show(parentFragmentManager, "stt_engine_picker")
        }
        binding.btnSaveSttKeys.setOnClickListener {
            val ctx = requireContext()
            VoicePreferences.setSarvamApiKey(ctx, binding.etSarvamApiKey.text?.toString().orEmpty())
            VoicePreferences.setGeminiApiKey(ctx, binding.etGeminiApiKey.text?.toString().orEmpty())
            VoicePreferences.setGroqApiKey(ctx, binding.etGroqApiKey.text?.toString().orEmpty())
            updateVoiceSummary()
            GlassToast.show(ctx, "API keys saved locally")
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

        // Populate locally stored optional API keys into masked password fields
        requireContext().let { ctx ->
            binding.etSarvamApiKey.setText(VoicePreferences.getSarvamApiKey(ctx))
            binding.etGeminiApiKey.setText(VoicePreferences.getGeminiApiKey(ctx))
            binding.etGroqApiKey.setText(VoicePreferences.getGroqApiKey(ctx))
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
        binding.btnVoiceLanguage.text = "Lang: ${VoicePreferences.getLanguageDisplayLabel(lang)}"
        binding.tvActiveSttProvider.text = "Active: ${VoicePreferences.getActiveSttProviderLabel(ctx)}"

        fun styleTogglePill(view: android.widget.TextView, active: Boolean) {
            view.setBackgroundResource(
                if (active) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill
            )
            view.setTextColor(if (active) onInverse else onSurface)
        }
        styleTogglePill(binding.btnLangTamil, lang == VoicePreferences.LANG_TAMIL)
        styleTogglePill(binding.btnLangEnglish, lang == VoicePreferences.LANG_ENGLISH)
        styleTogglePill(binding.btnLangAuto, lang == VoicePreferences.LANG_AUTO)

        binding.tvOpenAiTtsState.text = if (openAiOn) "ON" else "OFF"
        styleTogglePill(binding.tvOpenAiTtsState, openAiOn)

        binding.tvAutoSpeakState.text = if (autoSpeak) "ON" else "OFF"
        styleTogglePill(binding.tvAutoSpeakState, autoSpeak)
    }

    private fun updateSummary() {
        val ctx = requireContext()
        val cacheKb = AppCacheCleaner.measureTemporaryCacheBytes(ctx) / 1024
        binding.tvCacheSizeMeta.text = "Temp disk cache: ${cacheKb} KB • Tap to purge RAM & disk caches"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
