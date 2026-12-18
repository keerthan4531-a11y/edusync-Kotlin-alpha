package com.edusync.feature.student.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.remote.RemoteCertificate
import com.edusync.core.data.remote.RemoteShopItem
import com.edusync.core.data.remote.ShopAndCertRemoteApi
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.student.databinding.BottomSheetShopCertsBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class ShopAndCertBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetShopCertsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetShopCertsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        refreshData()
    }

    private fun refreshData() {
        val coins = SessionRepository.session.value?.coins ?: 0
        binding.tvShopBalance.text = "$coins Coins available  •  HMAC-verified Stage Certificates"

        viewLifecycleOwner.lifecycleScope.launch {
            val shopRes = ShopAndCertRemoteApi.fetchShopItems()
            val certRes = ShopAndCertRemoteApi.fetchMyCertificates()
            if (_binding == null) return@launch

            renderShopItems(shopRes.getOrDefault(emptyList()))
            renderCertificates(certRes.getOrDefault(emptyList()))
        }
    }

    private fun renderShopItems(items: List<RemoteShopItem>) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        binding.shopItemsContainer.removeAllViews()
        if (items.isEmpty()) {
            binding.shopItemsContainer.addView(TextView(ctx).apply {
                text = "Sign in to load Coding Shop items."
                textSize = 13f
                setTextColor(secondary)
            })
            return
        }

        items.forEach { item ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            val info = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(ctx).apply {
                text = item.name
                textSize = 14.5f
                setTextColor(onSurface)
            })
            info.addView(TextView(ctx).apply {
                text = item.description
                textSize = 12f
                setTextColor(secondary)
            })
            val buyBtn = TextView(ctx).apply {
                text = "${item.priceCoins} Coins"
                textSize = 12f
                setTextColor(onInverse)
                setBackgroundResource(DesignR.drawable.bg_primary_pill)
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                setOnClickListener {
                    Haptics.confirm(it)
                    viewLifecycleOwner.lifecycleScope.launch {
                        ShopAndCertRemoteApi.purchaseShopItem(item.id)
                            .onSuccess {
                                SessionRepository.restoreRemoteSessionIfPresent()
                                GlassToast.show(ctx, "Purchased ${item.name}!")
                                refreshData()
                            }
                            .onFailure { err ->
                                GlassToast.show(ctx, err.message ?: "Purchase failed")
                            }
                    }
                }
            }
            card.addView(info)
            card.addView(buyBtn)
            binding.shopItemsContainer.addView(card)
        }
    }

    private fun renderCertificates(certs: List<RemoteCertificate>) {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        binding.certContainer.removeAllViews()
        (1..4).forEach { stage ->
            val earned = certs.firstOrNull { it.stage == stage }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (8 * density).toInt() }
            }
            val info = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(ctx).apply {
                text = earned?.title ?: "Stage $stage Certificate"
                textSize = 14f
                setTextColor(onSurface)
            })
            info.addView(TextView(ctx).apply {
                text = if (earned != null) "Token: ${earned.verificationToken}" else "Unlock by reaching Stage $stage XP"
                textSize = 11.5f
                setTextColor(secondary)
            })
            val action = TextView(ctx).apply {
                text = if (earned != null) "Verified" else "Claim"
                textSize = 12f
                setTextColor(if (earned != null) onSurface else onInverse)
                setBackgroundResource(if (earned != null) DesignR.drawable.bg_glass_pill else DesignR.drawable.bg_primary_pill)
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                if (earned == null) {
                    setOnClickListener {
                        Haptics.confirm(it)
                        viewLifecycleOwner.lifecycleScope.launch {
                            ShopAndCertRemoteApi.issueCertificate(stage)
                                .onSuccess {
                                    GlassToast.show(ctx, "Stage $stage Certificate issued!")
                                    refreshData()
                                }
                                .onFailure { err ->
                                    GlassToast.show(ctx, err.message ?: "Not unlocked yet")
                                }
                        }
                    }
                }
            }
            row.addView(info)
            row.addView(action)
            binding.certContainer.addView(row)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
