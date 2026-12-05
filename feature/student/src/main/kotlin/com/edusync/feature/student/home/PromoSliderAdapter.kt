package com.edusync.feature.student.home

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.model.PromoSlide
import com.edusync.feature.student.databinding.ItemPromoSlideBinding

class PromoSliderAdapter(
    private val items: List<PromoSlide>,
    private val onExplore: ((PromoSlide) -> Unit)? = null
) : RecyclerView.Adapter<PromoSliderAdapter.Holder>() {

    private val screenPaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }

    class Holder(val binding: ItemPromoSlideBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemPromoSlideBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        ThemeManager.applyAppearanceToTree(binding.root)
        GlassRimHelper.applyToTree(binding.root)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.binding.tvPromoBadge.text = item.badge
        holder.binding.tvPromoBadge.setTextColor(item.accentHex.toInt())
        holder.binding.tvPromoTitle.text = item.title
        holder.binding.tvPromoSubtitle.text = item.subtitle
        val artRes = when (position % 3) {
            0 -> DesignR.drawable.img_slider_tech
            1 -> DesignR.drawable.img_slider_ai
            else -> DesignR.drawable.img_slider_capstone
        }
        holder.binding.ivPromoArt.setImageResource(artRes)
        if (ThemeManager.isLiquidGlass(holder.itemView.context)) {
            holder.binding.ivPromoArt.setLayerType(View.LAYER_TYPE_HARDWARE, screenPaint)
        } else {
            val r = 16f * holder.itemView.resources.displayMetrics.density
            holder.binding.ivPromoArt.setLayerType(View.LAYER_TYPE_NONE, null)
            holder.binding.ivPromoArt.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
            holder.binding.ivPromoArt.clipToOutline = true
        }
        val clickListener = View.OnClickListener { onExplore?.invoke(item) }
        holder.binding.promoCardRoot.setOnClickListener(clickListener)
        holder.binding.btnPromoCta.setOnClickListener(clickListener)
    }

    override fun getItemCount(): Int = items.size
}
