package com.edusync.feature.stage2.shop

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ChestClaimResult
import com.edusync.core.model.CodingShopItem
import com.edusync.core.model.DailyChestStatus
import com.edusync.feature.stage2.databinding.FragmentCodingShopBinding
import com.edusync.feature.stage2.databinding.ItemCodingShopBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clean Stage 2 -> Coding Shop screen.
 *
 * - Unified single currency: `Coins` everywhere (matching backend `UserDoc.coins` & `ShopItemDoc.price_coins`).
 * - Single top bar (`<` | `Coding Shop` | live `Coins` pill pinned via TopBarActionsController).
 * - Clean Daily Coding Chest card (`DAILY DROP`) with real 24h cooldown countdown and Reward Reveal dialog.
 * - Uniform 44dp rounded glass monochrome vector icons (zero raw Unicode emojis).
 * - Clear affordable vs insufficient-balance prices, Purchase Confirmation dialog, `Equip` / `Active ✓`
 *   toggle for owned themes/companions, and `Owned: N` badge for stackable Streak Shields.
 */
class CodingShopFragment : Fragment() {

    private var _binding: FragmentCodingShopBinding? = null
    private val binding get() = _binding!!

    private var selectedCategory = "ALL" // "ALL" | "THEME" | "POWERUP"
    private var isClaimingChest = false
    private var isPurchasing = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var currentCoins = 0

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

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackShop,
            minBottomDp = 164
        )
        binding.btnBackShop.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.shopEmptyState.configure(
            badge = "",
            title = "No items in this category",
            subtitle = "Switch tabs to browse all available rewards."
        )

        binding.shopFilterAll.setOnClickListener { setCategory("ALL") }
        binding.shopFilterThemes.setOnClickListener { setCategory("THEME") }
        binding.shopFilterPowerups.setOnClickListener { setCategory("POWERUP") }
        binding.btnRetryShop.setOnClickListener { loadShop(forceSkeleton = true) }
        binding.ptrShop.setOnRefreshListener { loadShop(forceSkeleton = false, finishPtr = true) }

        binding.btnClaimChest.setOnClickListener {
            if (!isClaimingChest) handleChestClaim()
        }

        currentCoins = SessionRepository.session.value?.coins ?: 0
        updateCoinsBadge(currentCoins)
        applyFilterTabs()

        val cached = Stage2Repository.shopItems.value
        if (cached.isNotEmpty()) {
            renderShopItems(cached)
        }
        loadShop(forceSkeleton = cached.isEmpty())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    SessionRepository.session.collect { user ->
                        currentCoins = user?.coins ?: 0
                        updateCoinsBadge(currentCoins)
                        if (_binding != null && Stage2Repository.shopItems.value.isNotEmpty()) {
                            renderShopItems(Stage2Repository.shopItems.value)
                        }
                    }
                }
                launch {
                    Stage2Repository.shopItems.collect { items ->
                        if (_binding != null && (!isInitialLoadInFlight || items.isNotEmpty())) {
                            renderShopItems(items)
                        }
                    }
                }
                launch {
                    Stage2Repository.dailyChestStatus.collect { status ->
                        renderChestState(status)
                    }
                }
                // Live cooldown ticker while on screen (updates every 30s — zero wasted battery)
                launch {
                    while (true) {
                        delay(30_000L)
                        if (_binding != null && !isClaimingChest) {
                            renderChestState(Stage2Repository.dailyChestStatus.value)
                        }
                    }
                }
            }
        }
    }

    private fun updateCoinsBadge(coins: Int) {
        _binding?.tvShopCoins?.text = "$coins Coins"
    }

    private fun setCategory(cat: String) {
        if (cat == selectedCategory) return
        selectedCategory = cat
        applyFilterTabs()
        renderShopItems(Stage2Repository.shopItems.value)
    }

    private fun applyFilterTabs() {
        val b = _binding ?: return
        val ctx = context ?: return
        val inactive = Color.parseColor("#CBD5E1")
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        listOf(
            b.shopFilterAll to "ALL",
            b.shopFilterThemes to "THEME",
            b.shopFilterPowerups to "POWERUP"
        ).forEach { (tab, key) ->
            val selected = key == selectedCategory
            tab.setBackgroundResource(
                if (selected) DesignR.drawable.bg_primary_pill else android.R.color.transparent
            )
            tab.setTextColor(if (selected) onInverse else inactive)
        }
    }

    private fun loadShop(forceSkeleton: Boolean, finishPtr: Boolean = false) {
        if (forceSkeleton) {
            isInitialLoadInFlight = true
            hasLoadError = false
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.shopSkeleton.root,
                emptyView = binding.shopEmptyState,
                errorView = binding.shopErrorCard,
                contentView = binding.shopContentContainer
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncShopState()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            if (finishPtr) binding.ptrShop.finishRefreshing()
            res.onSuccess { list ->
                hasLoadError = false
                renderChestState(Stage2Repository.dailyChestStatus.value)
                renderShopItems(list)
            }.onFailure {
                hasLoadError = Stage2Repository.shopItems.value.isEmpty()
                renderShopItems(Stage2Repository.shopItems.value)
            }
        }
    }

    private fun renderChestState(status: DailyChestStatus) {
        val b = _binding ?: return
        val ctx = context ?: return
        if (isClaimingChest) return

        val now = System.currentTimeMillis()
        val remainingMs = (status.nextClaimAtMs - now).coerceAtLeast(0L)
        val ready = status.canClaim || remainingMs <= 0L

        if (ready) {
            b.btnClaimChest.isEnabled = true
            b.btnClaimChest.alpha = 1f
            b.btnClaimChest.setBackgroundResource(DesignR.drawable.bg_primary_pill)
            b.pbClaimChest.visibility = View.GONE
            b.tvClaimChestLabel.text = "Claim Daily Chest"
            b.tvClaimChestLabel.setTextColor(
                ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
            )
        } else {
            val totalMins = (remainingMs / 60_000L).coerceAtLeast(1L)
            val hrs = totalMins / 60L
            val mins = totalMins % 60L
            b.btnClaimChest.isEnabled = false
            b.btnClaimChest.alpha = 0.78f
            b.btnClaimChest.setBackgroundResource(DesignR.drawable.bg_glass_pill)
            b.pbClaimChest.visibility = View.GONE
            b.tvClaimChestLabel.text = "Claimed ✓ • Next in ${hrs}h ${mins}m"
            b.tvClaimChestLabel.setTextColor(Color.parseColor("#CBD5E1"))
        }
    }

    private fun handleChestClaim() {
        val status = Stage2Repository.dailyChestStatus.value
        val now = System.currentTimeMillis()
        if (!status.canClaim && status.nextClaimAtMs > now) {
            renderChestState(status)
            return
        }

        val b = _binding ?: return
        isClaimingChest = true
        b.btnClaimChest.isEnabled = false
        b.btnClaimChest.alpha = 0.75f
        b.pbClaimChest.visibility = View.VISIBLE
        b.tvClaimChestLabel.text = "Opening Chest..."

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.claimDailyChestAsync()
            if (_binding == null || !isAdded) return@launch
            isClaimingChest = false
            binding.pbClaimChest.visibility = View.GONE
            renderChestState(Stage2Repository.dailyChestStatus.value)

            if (res.success) {
                Haptics.confirm(binding.btnClaimChest)
                ConfettiBurstView.trigger(binding.btnClaimChest)
                showChestRewardDialog(res)
            } else {
                GlassToast.show(requireContext(), res.message.ifBlank { "Couldn't open chest right now." })
            }
        }
    }

    private fun renderShopItems(allItems: List<CodingShopItem>) {
        val b = _binding ?: return
        val ctx = context ?: return

        val filtered = when (selectedCategory) {
            "THEME" -> allItems.filter { it.category.equals("THEME", true) || it.category.equals("COSMETIC", true) }
            "POWERUP" -> allItems.filter { it.category.equals("POWERUP", true) || it.category.equals("COMPANION", true) }
            else -> allItems
        }

        val state = when {
            isInitialLoadInFlight && allItems.isEmpty() -> ScreenUiState.Loading
            hasLoadError && allItems.isEmpty() -> ScreenUiState.Error("Couldn't load Coding Shop.")
            allItems.isEmpty() -> ScreenUiState.Empty
            else -> ScreenUiState.Success(allItems)
        }
        ScreenStateRenderer.apply(
            state = state,
            loadingView = b.shopSkeleton.root,
            emptyView = b.shopEmptyState,
            errorView = b.shopErrorCard,
            contentView = b.shopContentContainer
        )
        if (state !is ScreenUiState.Success) return

        val container = b.shopItemsContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)
        val green = Color.parseColor("#22C55E")
        val greenTint = ColorUtils.setAlphaComponent(green, 34)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        if (filtered.isEmpty()) {
            container.addView(TextView(ctx).apply {
                text = "No items in this category yet."
                textSize = 13f
                setTextColor(Color.parseColor("#94A3B8"))
                gravity = Gravity.CENTER
                val vPad = (28f * resources.displayMetrics.density).toInt()
                setPadding(0, vPad, 0, vPad)
            })
            return
        }

        filtered.forEach { item ->
            val row = ItemCodingShopBinding.inflate(inflater, container, false)
            row.tvShopItemName.text = item.name
            row.tvShopItemDesc.text = item.description
            row.ivShopItemIcon.setImageResource(iconResFor(item.iconKey, item.id))

            val count = maxOf(item.ownedCount, if (item.owned) 1 else 0)
            if (item.isStackable && count > 0) {
                row.tvShopOwnedBadge.visibility = View.VISIBLE
                row.tvShopOwnedBadge.text = "Owned: $count"
            } else {
                row.tvShopOwnedBadge.visibility = View.GONE
            }

            val affordable = currentCoins >= item.cost
            when {
                item.owned && !item.isStackable -> {
                    if (item.isEquipped) {
                        row.btnShopAction.text = "Active ✓"
                        row.btnShopAction.setTextColor(green)
                        row.btnShopAction.background = pillDrawable(greenTint)
                        row.btnShopAction.alpha = 1f
                        row.btnShopAction.setOnClickListener {
                            toggleEquip(item, equip = false)
                        }
                    } else {
                        row.btnShopAction.text = "Equip"
                        row.btnShopAction.setTextColor(accent)
                        row.btnShopAction.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 30))
                        row.btnShopAction.alpha = 1f
                        row.btnShopAction.setOnClickListener {
                            toggleEquip(item, equip = true)
                        }
                    }
                }
                affordable -> {
                    row.btnShopAction.text = "${item.cost} Coins"
                    row.btnShopAction.setTextColor(onInverse)
                    row.btnShopAction.setBackgroundResource(DesignR.drawable.bg_primary_pill)
                    row.btnShopAction.alpha = 1f
                    row.btnShopAction.setOnClickListener {
                        showPurchaseConfirmDialog(item)
                    }
                }
                else -> {
                    row.btnShopAction.text = "${item.cost} Coins"
                    row.btnShopAction.setTextColor(Color.parseColor("#94A3B8"))
                    row.btnShopAction.setBackgroundResource(DesignR.drawable.bg_glass_pill)
                    row.btnShopAction.alpha = 0.65f
                    row.btnShopAction.setOnClickListener {
                        val needed = (item.cost - currentCoins).coerceAtLeast(1)
                        GlassToast.show(ctx, "You need $needed more Coins to unlock ${item.name}")
                    }
                }
            }
            container.addView(row.root)
        }
    }

    private fun toggleEquip(item: CodingShopItem, equip: Boolean) {
        viewLifecycleOwner.lifecycleScope.launch {
            Haptics.nav(binding.root, dragging = false)
            Stage2Repository.equipShopItem(item.id, equip)
            if (_binding != null && isAdded) {
                GlassToast.show(
                    requireContext(),
                    if (equip) "${item.name} equipped!" else "${item.name} unequipped."
                )
            }
        }
    }

    private fun iconResFor(iconKey: String, itemId: String): Int = when {
        iconKey.contains("palette", true) || itemId.contains("cyber", true) -> DesignR.drawable.ic_palette_rounded
        iconKey.contains("style", true) || itemId.contains("dracula", true) -> DesignR.drawable.ic_style_rounded
        iconKey.contains("bug", true) || itemId.contains("duck", true) -> DesignR.drawable.ic_bug_vec
        iconKey.contains("bolt", true) || itemId.contains("boost", true) -> DesignR.drawable.ic_bolt_vec
        else -> DesignR.drawable.ic_shield_vec
    }

    private fun showPurchaseConfirmDialog(item: CodingShopItem) {
        val ctx = context ?: return
        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        val density = resources.displayMetrics.density
        val pad = (22f * density).toInt()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 22f * density
                setColor(Color.parseColor("#EE101727"))
                setStroke(1, Color.parseColor("#2AFFFFFF"))
            }
            setPadding(pad, pad, pad, pad)
        }
        card.addView(TextView(ctx).apply {
            text = "Redeem ${item.name} for ${item.cost} Coins?"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        card.addView(TextView(ctx).apply {
            text = item.description
            textSize = 13f
            setLineSpacing(3f * density, 1f)
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, (8f * density).toInt(), 0, (18f * density).toInt())
        })
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        row.addView(TextView(ctx).apply {
            text = "Cancel"
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding((16f * density).toInt(), (10f * density).toInt(), (16f * density).toInt(), (10f * density).toInt())
            setOnClickListener { dialog.dismiss() }
        })
        row.addView(TextView(ctx).apply {
            text = "Redeem"
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            background = pillDrawable(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            setTextColor(Color.parseColor("#090D16"))
            setPadding((18f * density).toInt(), (9f * density).toInt(), (18f * density).toInt(), (9f * density).toInt())
            setOnClickListener {
                if (isPurchasing) return@setOnClickListener
                isPurchasing = true
                dialog.dismiss()
                viewLifecycleOwner.lifecycleScope.launch {
                    val (ok, msg) = Stage2Repository.purchaseShopItemAsync(item.id)
                    if (_binding == null || !isAdded) return@launch
                    isPurchasing = false
                    if (ok) {
                        Haptics.confirm(binding.root)
                        ConfettiBurstView.trigger(binding.shopChestCard)
                    }
                    GlassToast.show(requireContext(), msg)
                }
            }
        })
        card.addView(row)
        GlassRimHelper.applyToTree(card)
        dialog.setContentView(card)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    private fun showChestRewardDialog(res: ChestClaimResult) {
        val ctx = context ?: return
        val dialog = Dialog(ctx).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        val density = resources.displayMetrics.density
        val pad = (24f * density).toInt()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f * density
                setColor(Color.parseColor("#EE101727"))
                setStroke(1, Color.parseColor("#3338BDF8"))
            }
            setPadding(pad, pad, pad, pad)
        }
        card.addView(TextView(ctx).apply {
            text = "DAILY CHEST OPENED"
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.09f
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.xp_gold))
        })
        card.addView(TextView(ctx).apply {
            text = "+${res.coinsAwarded} Coins"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, (12f * density).toInt(), 0, (4f * density).toInt())
        })
        if (res.xpAwarded > 0) {
            card.addView(TextView(ctx).apply {
                text = "+${res.xpAwarded} XP Bonus"
                textSize = 14.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            })
        }
        card.addView(TextView(ctx).apply {
            text = "Awesome"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = pillDrawable(Color.WHITE)
            setTextColor(Color.parseColor("#090D16"))
            setPadding(0, (11f * density).toInt(), 0, (11f * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (20f * density).toInt() }
            setOnClickListener { dialog.dismiss() }
        })
        GlassRimHelper.applyToTree(card)
        dialog.setContentView(card)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.84f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    private fun pillDrawable(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(color)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
