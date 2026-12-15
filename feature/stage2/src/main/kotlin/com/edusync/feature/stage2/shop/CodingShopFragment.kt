package com.edusync.feature.stage2.shop

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.model.CodingShopItem
import com.edusync.feature.stage2.databinding.FragmentCodingShopBinding
import kotlinx.coroutines.launch

class CodingShopFragment : Fragment() {

    private var _binding: FragmentCodingShopBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodingShopBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackShop)
        binding.btnClaimChest.setOnClickListener {
            val msg = Stage2Repository.claimWeeklyChest()
            GlassToast.show(requireContext(), msg)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    SessionRepository.session.collect { user ->
                        binding.tvShopCoins.text = "${user?.coins ?: 0} Coins"
                    }
                }
                launch {
                    Stage2Repository.shopItems.collect { renderShopItems(it) }
                }
            }
        }
    }

    private fun renderShopItems(items: List<CodingShopItem>) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        binding.shopItemsContainer.removeAllViews()
        items.forEach { item ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * density).toInt()
                }
            }
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(ctx).apply {
                text = "${item.icon} ${item.name}"
                textSize = 15f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            textCol.addView(TextView(ctx).apply {
                text = item.description
                textSize = 12.5f
                setTextColor(secondary)
            })

            val btnBuy = TextView(ctx).apply {
                text = if (item.owned) "Owned " else "${item.cost} Pts"
                textSize = 12f
                setTextColor(if (item.owned) onSurface else onInverse)
                setBackgroundResource(
                    if (item.owned) com.edusync.core.designsystem.R.drawable.bg_glass_pill
                    else com.edusync.core.designsystem.R.drawable.bg_primary_pill
                )
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                setOnClickListener {
                    val msg = Stage2Repository.purchaseShopItem(item.id)
                    GlassToast.show(ctx, msg)
                }
            }

            card.addView(textCol)
            card.addView(btnBuy)
            binding.shopItemsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
