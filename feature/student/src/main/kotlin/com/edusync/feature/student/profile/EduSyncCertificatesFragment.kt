package com.edusync.feature.student.profile

import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.remote.RemoteCertificate
import com.edusync.core.data.remote.ShopAndCertRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.databinding.FragmentPortfolioListBinding
import kotlinx.coroutines.launch

class EduSyncCertificatesFragment : Fragment() {

    private var _binding: FragmentPortfolioListBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPortfolioListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.scrollPortfolio)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.scrollPortfolio,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (120 * density).toInt()
        )
        binding.btnAddPortfolioItem.visibility = View.GONE
        binding.emptyPortfolioState.configure(
            badge = "",
            title = "No certificates yet",
            subtitle = "Complete learning stages to unlock verified EduSync certificates.",
            actionLabel = "Refresh",
            onAction = { loadCertificates() }
        )
        binding.ptrPortfolio.setOnRefreshListener { loadCertificates(finishPtr = true) }
        loadCertificates()
    }

    private fun loadCertificates(finishPtr: Boolean = false) {
        binding.pbPortfolioLoading.visibility = View.VISIBLE
        binding.emptyPortfolioState.setEmptyVisible(false)
        binding.portfolioItemsContainer.removeAllViews()

        viewLifecycleOwner.lifecycleScope.launch {
            val res = ShopAndCertRemoteApi.fetchMyCertificates()
            if (_binding == null) return@launch
            if (finishPtr) binding.ptrPortfolio.finishRefreshing()
            binding.pbPortfolioLoading.visibility = View.GONE
            res.onSuccess { certs -> renderCertificates(certs) }
                .onFailure {
                    binding.emptyPortfolioState.setEmptyVisible(true)
                }
        }
    }

    private fun renderCertificates(certs: List<RemoteCertificate>) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        binding.portfolioItemsContainer.removeAllViews()
        binding.portfolioStateContainer.visibility = View.GONE

        (1..4).forEach { stage ->
            val earned = certs.firstOrNull { it.stage == stage }
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding(
                    (16 * density).toInt(),
                    (14 * density).toInt(),
                    (16 * density).toInt(),
                    (14 * density).toInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (10 * density).toInt() }
            }
            val info = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(ctx).apply {
                text = earned?.title ?: "Stage $stage Certificate"
                textSize = 14.5f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(onSurface)
            })
            info.addView(TextView(ctx).apply {
                text = if (earned != null) "Verified • ${earned.issuedAt}" else "Complete Stage $stage XP to claim"
                textSize = 12f
                setTextColor(secondary)
                setPadding(0, (3 * density).toInt(), 0, 0)
            })
            val action = TextView(ctx).apply {
                text = if (earned != null) "Verified" else "Claim"
                textSize = 12f
                typeface = displayFont
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (earned != null) onSurface else onInverse)
                setBackgroundResource(if (earned != null) DesignR.drawable.bg_glass_pill else DesignR.drawable.bg_primary_pill)
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
                if (earned == null) {
                    setOnClickListener {
                        Haptics.confirm(it)
                        viewLifecycleOwner.lifecycleScope.launch {
                            ShopAndCertRemoteApi.issueCertificate(stage)
                                .onSuccess {
                                    GlassToast.show(ctx, "Stage $stage Certificate issued!")
                                    loadCertificates()
                                }
                                .onFailure { err ->
                                    GlassToast.show(ctx, err.message ?: "Not unlocked yet")
                                }
                        }
                    }
                }
            }
            card.addView(info)
            card.addView(action)
            binding.portfolioItemsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
