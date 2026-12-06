package com.edusync.feature.student.home

import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.DesignTokens
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamBitmapDecoder
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.PromoSlide
import com.edusync.feature.student.databinding.ItemPromoSlideBinding

class PromoSliderAdapter(
    private val items: List<PromoSlide>,
    private val onExplore: ((PromoSlide) -> Unit)? = null
) : RecyclerView.Adapter<PromoSliderAdapter.Holder>() {

    class Holder(val binding: ItemPromoSlideBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemPromoSlideBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        val density = parent.resources.displayMetrics.density
        val cardRadius = DesignTokens.RADIUS_CARD_DP * density

        // Clip artwork + bottom scrim cleanly to card radius without clipping outer Neumorphism shadows
        binding.promoArtFrame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cardRadius)
            }
        }
        binding.promoArtFrame.clipToOutline = true
        if (!ThemeManager.isLiquidGlass(parent.context)) {
            binding.promoArtFrame.foreground = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cardRadius
                setColor(0x00000000)
                setStroke(
                    (1f * density).toInt().coerceAtLeast(1),
                    if (ThemeManager.isLightNeumorphism(parent.context)) 0x260B1220 else 0x20FFFFFF
                )
            }
        }

        // Pill radius on editorial badge and CTA
        binding.btnPromoCta.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(0xF5FFFFFF.toInt())
        }

        ThemeManager.applyAppearanceToTree(binding.root)
        GlassRimHelper.applyToTree(binding.root)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val density = holder.itemView.resources.displayMetrics.density

        holder.binding.tvPromoBadge.text = item.badge
        holder.binding.tvPromoBadge.setTextColor(0xFFFFFFFF.toInt())
        holder.binding.tvPromoBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(0xB80A0D16.toInt())
            setStroke((1f * density).toInt().coerceAtLeast(1), item.accentHex.toInt())
        }

        holder.binding.tvPromoTitle.text = item.title
        holder.binding.tvPromoSubtitle.text = item.subtitle

        val artRes = when (position % 3) {
            0 -> DesignR.drawable.img_slider_tech
            1 -> DesignR.drawable.img_slider_ai
            else -> DesignR.drawable.img_slider_capstone
        }
        LowRamBitmapDecoder.loadInto(
            holder.binding.ivPromoArt,
            artRes,
            reqWidthDp = 340,
            reqHeightDp = 180,
            opaque = true
        )

        val clickListener = View.OnClickListener { onExplore?.invoke(item) }
        holder.binding.promoCardRoot.setOnClickListener(clickListener)
        holder.binding.btnPromoCta.setOnClickListener(clickListener)
    }

    override fun getItemCount(): Int = items.size
}
