package com.edusync.mobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.remote.AppConfigStore
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.AppCacheCleaner
import com.edusync.core.designsystem.UIengine.LiquidGlassShaderKit
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.ScrollStateRegistry
import com.edusync.core.designsystem.UIengine.SectionStyleUnifier
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2SurfaceDrawable
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.glass.IosPageChromeHelper
import com.edusync.core.designsystem.glass.Motion
import com.edusync.core.designsystem.glass.NavLens
import com.edusync.core.model.UserRole
import com.edusync.core.model.UserSession
import com.edusync.feature.aiadmin.models.AiAdminModelsFragment
import com.edusync.feature.aiadmin.routing.AiAdminRoutingFragment
import com.edusync.feature.aiadmin.studio.AiAdminStudioFragment
import com.edusync.feature.aiadmin.telemetry.AiAdminTelemetryFragment
import com.edusync.feature.faculty.classrooms.FacultyClassroomsFragment
import com.edusync.feature.faculty.dashboard.FacultyDashboardFragment
import com.edusync.feature.faculty.schedule.FacultyScheduleFragment
import com.edusync.feature.faculty.students.FacultyStudentsFragment
import com.edusync.feature.hod.approvals.HodApprovalsFragment
import com.edusync.feature.hod.curriculum.HodCurriculumFragment
import com.edusync.feature.hod.dashboard.HodDashboardFragment
import com.edusync.feature.hod.faculty.HodFacultyFragment
import com.edusync.feature.student.classrooms.ClassroomsFragment
import com.edusync.feature.student.home.StudentHomeFragment
import com.edusync.feature.student.mail.MailFragment
import com.edusync.feature.student.notifications.NotificationsFragment
import com.edusync.feature.student.profile.ProfileFragment
import com.edusync.feature.student.stages.StagesFragment
import com.edusync.mobile.databinding.ActivityMainBinding
import com.edusync.mobile.notifications.EduSyncSystemNotifier
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var selectedTabIndex = 0
    private var renderedRole: UserRole? = null
    private var isRestoringActivity = false
    private var lastHandledSessionKey: Pair<String, UserRole>? = null
    private var hasHandledInitialSession = false
    private var maintenanceDialog: androidx.appcompat.app.AlertDialog? = null
    private var pendingOpenNotifications = false
    private var askedNotifPermission = false

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission result handled gracefully in EduSyncSystemNotifier */ }

    data class NavTab(val label: String, val iconRes: Int)

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SELECTED_TAB, selectedTabIndex)
    }

    private val engineTierListener = AdaptiveUiEngine.TierChangeListener { caps ->
        if (!isFinishing && !isDestroyed) {
            AppCacheCleaner.trimForTier(caps.tier)
            refreshGlassTree(binding.rootContainer)
            binding.glassSource.invalidate()
            supportFragmentManager.findFragmentById(R.id.fragmentContainer)?.view?.let { fragRoot ->
                LowRamRenderGuard.optimizeScrollTree(fragRoot)
                fragRoot.invalidate()
            }
            binding.rootContainer.invalidate()
        }
    }

    private fun refreshGlassTree(view: View) {
        if (view is com.edusync.core.designsystem.glass.GlassView) {
            view.refreshCapabilities()
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                refreshGlassTree(view.getChildAt(i))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AdaptiveUiEngine.ensureInitialized(this)
        isRestoringActivity = savedInstanceState != null
        selectedTabIndex = savedInstanceState?.getInt(KEY_SELECTED_TAB, 0) ?: 0
        pendingOpenNotifications = intent?.getBooleanExtra(EduSyncSystemNotifier.EXTRA_OPEN_NOTIFICATIONS, false) == true
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState == null) {
            val insetsController = androidx.core.view.WindowInsetsControllerCompat(window, binding.root)
            insetsController.isAppearanceLightStatusBars = false
            insetsController.isAppearanceLightNavigationBars = false
            binding.fragmentContainer.scaleX = SPLASH_REVEAL_START_SCALE
            binding.fragmentContainer.scaleY = SPLASH_REVEAL_START_SCALE
            binding.introOverlay.start(
                onExitStart = { animateSplashReveal() },
                onFinished = {
                    binding.fragmentContainer.animate().cancel()
                    binding.fragmentContainer.scaleX = 1f
                    binding.fragmentContainer.scaleY = 1f
                    val isLight = ThemeManager.isLightNeumorphism(this)
                    insetsController.isAppearanceLightStatusBars = isLight
                    insetsController.isAppearanceLightNavigationBars = isLight
                }
            )
        } else {
            binding.introOverlay.skipImmediately()
        }

        configureMaterialBackdrop()

        binding.topBarWrapper.setSource(binding.glassSource)
        binding.navGlassContainer.setSource(binding.glassSource)
        binding.aiOrbContainer.setSource(binding.glassSource)

        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?
                ) {
                    if (f is androidx.fragment.app.DialogFragment) return
                    v.post {
                        ThemeManager.applyAppearanceToTree(v)
                        GlassRimHelper.applyToTree(v)
                        LowRamRenderGuard.optimizeScrollTree(v)
                        SectionStyleUnifier.unifyScrollSurfaces(v)
                        hideTopBackButtons(v)
                        applySafeScrollPadding(v)
                        val scrollKey = scrollKeyFor(f)
                        val handlesOwnScroll = f is NotificationsFragment || f is MailFragment
                        val hasSavedScroll = !handlesOwnScroll && ScrollStateRegistry.hasSavedState(scrollKey)
                        if (f !is LoginFragment && !hasSavedScroll) {
                            UiMotionKit.animateStaggeredEntrance(v)
                        }
                        val session = SessionRepository.session.value
                        if (session != null && binding.topBarWrapper.visibility == View.VISIBLE) {
                            syncTopBarForFragment(f)
                            liftTopBarActions(f, v)
                            val fallback = tabsForRole(session.role).getOrNull(selectedTabIndex)?.label
                            val hasTopBack = supportFragmentManager.backStackEntryCount > 0
                            IosPageChromeHelper.enhanceFragmentView(
                                root = v,
                                fallbackTitle = fallback,
                                hideInlineBackButtons = hasTopBack
                            ) { frac, title ->
                                updateScrollReactiveTopBar(frac, title)
                            }
                        }
                        if (hasSavedScroll) {
                            ScrollStateRegistry.restoreTree(scrollKey, v)
                        }
                    }
                }

                override fun onFragmentPaused(fm: FragmentManager, f: Fragment) {
                    if (f is androidx.fragment.app.DialogFragment || f is LoginFragment) return
                    if (f is NotificationsFragment || f is MailFragment) return
                    f.view?.let { v -> ScrollStateRegistry.saveTree(scrollKeyFor(f), v) }
                }

                override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
                    if (f is androidx.fragment.app.DialogFragment || f is LoginFragment) return
                    val inMainContainer = f.id == R.id.fragmentContainer ||
                        (f.view?.parent as? View)?.id == R.id.fragmentContainer
                    if (inMainContainer && binding.topBarWrapper.visibility == View.VISIBLE) {
                        syncTopBarForFragment(f)
                        f.view?.let { v -> liftTopBarActions(f, v) }
                    }
                }

                override fun onFragmentViewDestroyed(fm: FragmentManager, f: Fragment) {
                    if (f is androidx.fragment.app.DialogFragment) return
                    if (f !is LoginFragment && f !is NotificationsFragment && f !is MailFragment) {
                        f.view?.let { v -> ScrollStateRegistry.saveTree(scrollKeyFor(f), v) }
                    }
                    TopBarActionsController.onFragmentViewDestroyed(f, binding.topBarActionsContainer)
                }
            },
            true
        )

        binding.rootContainer.post {
            ThemeManager.applyAppearanceToTree(binding.rootContainer)
            GlassRimHelper.applyToTree(binding.topBarWrapper)
        }

        applyEdgeToEdgeInsets()
        setupTopBarAndOrbActions()
        observeRemoteAppControl()

        supportFragmentManager.addOnBackStackChangedListener {
            syncTopBarBackVisibility()
            setBottomDockHidden(hidden = false, animate = true)
            updateScrollReactiveTopBar(0f, null)
        }

        binding.introOverlay.post {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    launch {
                        MailAndNotifRepository.mails.collect { updateTopMailUnreadDot() }
                    }
                    launch {
                        MailAndNotifRepository.notifications.collect { updateTopMailUnreadDot() }
                    }
                    launch {
                        MailAndNotifRepository.unreadNotifCount.collect { updateTopMailUnreadDot() }
                    }
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    SessionRepository.session
                        .distinctUntilChangedBy { it?.id to it?.role }
                        .collect { session ->
                            val sessionKey = session?.let { it.id to it.role }
                            val isSameSessionResume = hasHandledInitialSession && sessionKey == lastHandledSessionKey
                            hasHandledInitialSession = true
                            lastHandledSessionKey = sessionKey

                            if (session == null) {
                                isRestoringActivity = false
                                renderedRole = null
                                // Clear saved scroll offsets on sign-out / account switch
                                ScrollStateRegistry.clearAll()
                                if (isSameSessionResume &&
                                    supportFragmentManager.findFragmentById(R.id.fragmentContainer) is LoginFragment
                                ) {
                                    binding.introOverlay.markAppReady()
                                    return@collect
                                }
                                binding.topBarWrapper.visibility = View.GONE
                                binding.bottomDockRow.visibility = View.GONE
                                binding.navLens.dismiss()
                                commitFluidPage(
                                    fragment = LoginFragment(),
                                    clearBackStack = true
                                )
                            } else {
                                EduSyncApp.attachE2eeKeysForUser(this@MainActivity, session.id)
                                val hasExistingFragment =
                                    supportFragmentManager.findFragmentById(R.id.fragmentContainer) != null
                                val keepCurrentScreen = (isRestoringActivity || isSameSessionResume) && hasExistingFragment
                                isRestoringActivity = false
                                binding.topBarWrapper.visibility = View.VISIBLE
                                binding.bottomDockRow.visibility = View.VISIBLE
                                // Top bar Mail & Notifications icons are controlled by syncTopBarForFragment (Home pages only).
                                binding.btnTopMail.visibility = View.VISIBLE
                                updateTopMailUnreadDot()
                                if (!keepCurrentScreen) {
                                    selectedTabIndex = 0
                                }
                                buildBottomNavTabs(session)
                                syncTopBarBackVisibility()
                                if (!keepCurrentScreen) {
                                    openTab(session, 0)
                                }
                                requestNotificationPermissionIfNeeded()
                                if (pendingOpenNotifications) {
                                    pendingOpenNotifications = false
                                    openNotifications()
                                }
                            }
                            binding.introOverlay.markAppReady()
                        }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EduSyncSystemNotifier.EXTRA_OPEN_NOTIFICATIONS, false)) {
            if (SessionRepository.session.value != null) {
                openNotifications()
            } else {
                pendingOpenNotifications = true
            }
        }
    }

    private fun hideTopBackButtons(root: View) {
        val entryName = runCatching { root.resources.getResourceEntryName(root.id) }.getOrNull()
        if (entryName != null && entryName.startsWith("btnBack")) {
            root.visibility = View.GONE
            return
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                hideTopBackButtons(root.getChildAt(i))
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (askedNotifPermission) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                askedNotifPermission = true
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AdaptiveUiEngine.addListener(engineTierListener)
        AdaptiveUiEngine.attachWindow(window, this)
        AppConfigStore.refreshAsync()
        LiveSyncCoordinator.onAppResumed()
    }

    override fun onPause() {
        LiveSyncCoordinator.onAppPaused()
        AdaptiveUiEngine.detachWindow()
        AdaptiveUiEngine.removeListener(engineTierListener)
        super.onPause()
    }

    private fun observeRemoteAppControl() {
        lifecycleScope.launch {
            AppConfigStore.config.collect { cfg ->
                if (isFinishing || isDestroyed) return@collect
                if (cfg.maintenanceMode) {
                    val msg = cfg.maintenanceMessage.ifBlank {
                        "EduSync is currently undergoing scheduled maintenance. Please check back shortly."
                    }
                    if (maintenanceDialog?.isShowing != true) {
                        maintenanceDialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this@MainActivity)
                            .setTitle("Maintenance Mode")
                            .setMessage(msg)
                            .setCancelable(false)
                            .setPositiveButton("Retry") { _, _ -> AppConfigStore.refreshAsync() }
                            .show()
                    } else {
                        maintenanceDialog?.setMessage(msg)
                    }
                } else {
                    maintenanceDialog?.dismiss()
                    maintenanceDialog = null
                }
            }
        }
    }

    private fun configureMaterialBackdrop() {
        when {
            ThemeManager.isNeumorphism2Dark(this) -> {
                binding.rootContainer.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu2_dark_backdrop)
                binding.glassSource.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu2_dark_backdrop)
                binding.rootContainer.clipChildren = false
                binding.bottomDockRow.clipChildren = false
                binding.navGlassContainer.elevation = 0f
                binding.aiOrbContainer.elevation = 0f
                val density = resources.displayMetrics.density
                val innerOrbHolder = binding.aiOrbContainer.getChildAt(0) as? ViewGroup
                innerOrbHolder?.getChildAt(0)?.let { disc ->
                    disc.background = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.NEON_ORB,
                        Neumorph2Tokens.RADIUS_PILL_DP * density,
                        density
                    )
                    disc.setTag(com.edusync.core.designsystem.R.id.tag_neu2_dark_applied, "locked")
                }
                binding.ivAiOrbSpark.imageTintList = null
                binding.ivAiOrbSpark.setColorFilter(android.graphics.Color.WHITE)
            }
            ThemeManager.isDarkNeumorphism(this) -> {
                binding.rootContainer.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_dark_backdrop)
                binding.glassSource.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_dark_backdrop)
                binding.rootContainer.clipChildren = false
                binding.bottomDockRow.clipChildren = false
                binding.navGlassContainer.elevation = 0f
                binding.aiOrbContainer.elevation = 0f
            }
            ThemeManager.isLightNeumorphism(this) -> {
                binding.rootContainer.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_light_backdrop)
                binding.glassSource.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_light_backdrop)
                binding.rootContainer.clipChildren = false
                binding.bottomDockRow.clipChildren = false
                binding.navGlassContainer.elevation = 0f
                binding.aiOrbContainer.elevation = 0f
            }
            ThemeManager.isPureBlackLiquidGlass(this) -> {
                binding.rootContainer.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_liquid_black_backdrop)
                binding.glassSource.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_liquid_black_backdrop)
                binding.topBarWrapper.setBackdropFraction(TOP_BAR_REST_FROST)
                binding.topBarWrapper.setTint(0x3D000000)
                binding.navGlassContainer.setTint(0x6608090C)
                binding.aiOrbContainer.setTint(0x6608090C)
            }
            else -> {
                binding.topBarWrapper.setBackdropFraction(TOP_BAR_REST_FROST)
                binding.topBarWrapper.setTint(TOP_BAR_REST_TINT)
            }
        }
    }

    private fun updateScrollReactiveTopBar(fraction: Float, inferredTitle: String?) {
        val f = fraction.coerceIn(0f, 1f)
        if (ThemeManager.isLiquidGlass(this)) {
            val alpha = (TOP_BAR_REST_ALPHA + (TOP_BAR_SCROLLED_ALPHA - TOP_BAR_REST_ALPHA) * f)
                .toInt()
                .coerceIn(0, 255)
            val baseRgb = if (ThemeManager.isPureBlackLiquidGlass(this)) 0x000000 else TOP_BAR_BASE_RGB
            binding.topBarWrapper.setTint((alpha shl 24) or baseRgb)
            binding.topBarWrapper.setBackdropFraction(
                TOP_BAR_REST_FROST + (1f - TOP_BAR_REST_FROST) * f
            )
        }
        val currentTitle = binding.tvBrandTitle.text?.toString().orEmpty()
        val showContext = !inferredTitle.isNullOrBlank() &&
            !inferredTitle.equals(currentTitle, ignoreCase = true) &&
            f > 0.25f
        if (showContext) {
            binding.tvCollapsedContext.text = inferredTitle
            binding.tvCollapsedContext.visibility = View.VISIBLE
            binding.tvCollapsedContext.alpha = ((f - 0.25f) / 0.75f).coerceIn(0f, 1f)
            binding.tvCollapsedContext.translationY = (1f - f) * 4f * resources.displayMetrics.density
        } else {
            binding.tvCollapsedContext.alpha = 0f
            binding.tvCollapsedContext.visibility = View.GONE
        }
    }

    private fun syncTopBarBackVisibility() {
        val hasBack = supportFragmentManager.backStackEntryCount > 0
        binding.btnTopBack.visibility = if (hasBack) View.VISIBLE else View.GONE
        val activeFragment = supportFragmentManager.findFragmentById(R.id.fragmentContainer)
        syncTopBarForFragment(activeFragment)
    }

    private fun syncTopBarForFragment(fragment: Fragment?) {
        val header = TopBarTitleResolver.resolve(fragment)
        val hasBack = supportFragmentManager.backStackEntryCount > 0
        val showBrand = header.isHome && !hasBack
        binding.ivBrandLogo.visibility = if (showBrand) View.VISIBLE else View.GONE
        binding.topMailWrapper.visibility = if (showBrand) View.VISIBLE else View.GONE
        binding.btnControlOrb.visibility = if (showBrand) View.VISIBLE else View.GONE
        if (showBrand) {
            TopBarActionsController.clear(binding.topBarActionsContainer)
        }
        val dynamicTitle = fragment?.arguments?.getString("arg_top_title")?.takeIf { it.isNotBlank() }
        binding.tvBrandTitle.text = when {
            showBrand -> "EduSync"
            dynamicTitle != null -> dynamicTitle
            else -> header.title
        }
        binding.tvBrandTitle.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            if (showBrand) 23f else 20f
        )
        binding.tvBrandTitle.letterSpacing = if (showBrand) -0.03f else -0.02f
        val brandFont = androidx.core.content.res.ResourcesCompat.getFont(
            this,
            com.edusync.core.designsystem.R.font.plus_jakarta_sans_extrabold
        )
        binding.tvBrandTitle.setTypeface(brandFont, android.graphics.Typeface.BOLD)
        binding.tvBrandTitle.setTag(
            com.edusync.core.designsystem.R.id.tag_font_applied,
            "BRAND_LOCK"
        )
    }

    private var lastSystemTopInset = 0
    private var lastSystemBottomInset = 0

    private fun applyEdgeToEdgeInsets() {
        UiSafeInsetsHelper.installEdgeToEdgeWithIme(
            rootContainer = binding.rootContainer,
            fragmentContainer = binding.fragmentContainer
        ) { metrics ->
            lastSystemTopInset = metrics.topSystemInset
            lastSystemBottomInset = metrics.bottomSystemInset
            binding.topBarWrapper.updatePadding(top = metrics.topSystemInset)

            val params = binding.bottomDockRow.layoutParams as android.widget.FrameLayout.LayoutParams
            val baseBottom = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.meetube_nav_bottom_margin)
            params.bottomMargin = baseBottom + metrics.bottomSystemInset
            binding.bottomDockRow.layoutParams = params

            if (metrics.isKeyboardOpen) {
                setBottomDockHidden(hidden = true, animate = true)
            } else {
                setBottomDockHidden(hidden = false, animate = true)
            }

            supportFragmentManager.findFragmentById(R.id.fragmentContainer)?.view?.let { v ->
                applySafeScrollPadding(v)
            }
        }
    }

    private fun liftTopBarActions(fragment: Fragment, fragmentRoot: View) {
        val density = resources.displayMetrics.density
        val titleH = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.mobile_title_bar_height)
        val safeTop = lastSystemTopInset + titleH + (12f * density).toInt()
        TopBarActionsController.attach(
            fragment = fragment,
            fragmentRoot = fragmentRoot,
            container = binding.topBarActionsContainer,
            safeTopPadPx = safeTop
        )
    }

    private fun applySafeScrollPadding(fragmentRoot: View) {
        if (binding.topBarWrapper.visibility != View.VISIBLE) return
        if (fragmentRoot.tag == "custom_chat_insets") return
        val density = resources.displayMetrics.density
        val titleH = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.mobile_title_bar_height)
        val navH = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.meetube_nav_height)
        val navBottom = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.meetube_nav_bottom_margin)
        val minTopPad = lastSystemTopInset + titleH + (12 * density).toInt()
        val minBottomPad = lastSystemBottomInset + navH + navBottom + (20 * density).toInt()

        UiSafeInsetsHelper.applySafeScrollPadding(
            fragmentRoot = fragmentRoot,
            minTopPad = minTopPad,
            minBottomPad = minBottomPad
        )
    }

    private fun setupTopBarAndOrbActions() {
        binding.btnTopBack.setOnClickListener {
            Haptics.nav(it, dragging = false)
            // Route top-bar "<" through the exact same dispatcher as system Back
            if (onBackPressedDispatcher.hasEnabledCallbacks()) {
                onBackPressedDispatcher.onBackPressed()
            } else if (supportFragmentManager.backStackEntryCount > 0) {
                supportFragmentManager.popBackStack()
            }
        }

        binding.btnTopMail.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openCampusMail()
        }

        binding.btnControlOrb.setOnClickListener {
            Haptics.nav(it, dragging = false)
            openNotifications()
        }

        // Detached iOS 26 Circular INIXA AI Orb: reliable click opens INIXA AI page; long-press starts Live Voice
        binding.aiOrbContainer.translationX = 0f
        binding.aiOrbContainer.translationY = 0f
        LiquidGlassShaderKit.attachGelPressAndSpecular(binding.aiOrbContainer) { x, y, strength ->
            binding.aiOrbContainer.setTouchSpecular(x, y, strength)
        }
        binding.aiOrbContainer.setOnClickListener { orb ->
            if (isFinishing || isDestroyed || supportFragmentManager.isStateSaved) return@setOnClickListener
            if (supportFragmentManager.findFragmentByTag("ai_stub") != null) return@setOnClickListener
            Haptics.nav(orb, dragging = false)
            AiStubBottomSheet().show(supportFragmentManager, "ai_stub")
        }
        binding.aiOrbContainer.setOnLongClickListener { orb ->
            if (isFinishing || isDestroyed || supportFragmentManager.isStateSaved) return@setOnLongClickListener false
            if (supportFragmentManager.findFragmentByTag("ai_stub_live") != null) return@setOnLongClickListener true
            Haptics.confirm(orb)
            AiStubBottomSheet.newInstance(startInLiveVoice = true)
                .show(supportFragmentManager, "ai_stub_live")
            true
        }

        supportFragmentManager.setFragmentResultListener(
            "edusync_open_live_voice",
            this
        ) { _, _ ->
            if (!isFinishing && !isDestroyed) {
                AiStubBottomSheet.newInstance(startInLiveVoice = true)
                    .show(supportFragmentManager, "ai_stub_live")
            }
        }

        supportFragmentManager.setFragmentResultListener(
            "edusync_agent_navigate",
            this
        ) { _, bundle ->
            val screen = bundle.getString("screen").orEmpty()
            val session = SessionRepository.session.value ?: return@setFragmentResultListener
            when (screen) {
                "mail" -> {
                    val mailId = bundle.getString("target_id").orEmpty().ifBlank { null }
                    openCampusMail(openMailId = mailId)
                }
                "notifications" -> openNotifications()
                "home" -> openTab(session, 0)
                "stages" -> openTab(session, 1)
                "classrooms" -> openTab(session, 2)
                "profile" -> {
                    if (session.role == UserRole.STUDENT) {
                        openTab(session, 3)
                    } else {
                        openStaffProfile()
                    }
                }
                "settings" -> {
                    if (session.role == UserRole.STUDENT) {
                        openTab(session, 3)
                    } else {
                        openStaffProfile()
                    }
                }
            }
        }
    }

    private fun updateTopMailUnreadDot() {
        val hasUnreadMail = MailAndNotifRepository.mails.value.any { !it.isTrash && !it.isSentByMe && !it.isRead }
        val hasUnreadNotif = MailAndNotifRepository.unreadNotifCount.value > 0
        binding.dotTopMailUnread.visibility = if (hasUnreadMail) View.VISIBLE else View.GONE
        binding.dotTopNotifUnread.visibility = if (hasUnreadNotif) View.VISIBLE else View.GONE
    }

    private fun openCampusMail(openMailId: String? = null) {
        setBottomDockHidden(hidden = false, animate = true)
        val frag = MailFragment.newInstance(showAlerts = false, openMailId = openMailId)
        syncTopBarForFragment(frag)
        commitFluidPage(
            fragment = frag,
            addToBackStackName = "campus_mail"
        )
    }

    fun openNotifications() {
        if (SessionRepository.session.value == null) return
        setBottomDockHidden(hidden = false, animate = true)
        val frag = NotificationsFragment()
        syncTopBarForFragment(frag)
        commitFluidPage(
            fragment = frag,
            addToBackStackName = "notifications"
        )
    }

    fun openStaffProfile() {
        val session = SessionRepository.session.value ?: return
        setBottomDockHidden(hidden = false, animate = true)
        if (session.role == UserRole.STUDENT) {
            openTab(session, 3)
        } else {
            val frag = StaffProfileFragment()
            syncTopBarForFragment(frag)
            commitFluidPage(
                fragment = frag,
                addToBackStackName = "staff_profile"
            )
        }
    }

    /**
     * Commits a full-page replacement with the shared GPU-only fluid transition and frost reveal.
     */
    private fun commitFluidPage(
        fragment: Fragment,
        addToBackStackName: String? = null,
        clearBackStack: Boolean = false
    ) {
        if (isFinishing || isDestroyed) return
        // Capture current fragment scroll position right before swapping views
        supportFragmentManager.findFragmentById(R.id.fragmentContainer)?.let { current ->
            if (current !is LoginFragment && current !is NotificationsFragment && current !is MailFragment) {
                current.view?.let { v -> ScrollStateRegistry.saveTree(scrollKeyFor(current), v) }
            }
        }
        Motion.frostIn(binding.fragmentContainer)
        val stateSaved = supportFragmentManager.isStateSaved
        if (clearBackStack && !stateSaved) {
            supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        val transaction = supportFragmentManager.beginTransaction()
        UiMotionKit.applyFluidTransition(transaction)
            .replace(R.id.fragmentContainer, fragment)
        if (addToBackStackName != null) {
            transaction.addToBackStack(addToBackStackName)
        }
        if (stateSaved) {
            transaction.commitAllowingStateLoss()
        } else {
            transaction.commit()
        }
    }

    private fun animateSplashReveal() {
        val caps = AdaptiveUiEngine.capabilities(this)
        val duration = (320L * caps.animationDurationScale).toLong().coerceIn(150L, 350L)
        val container = binding.fragmentContainer
        container.animate().cancel()
        container.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(duration)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .start()
    }

    /**
     * Signature iOS 26 4-tab floating capsule layout per role (paired with detached circular INIXA AI orb).
     */
    private fun tabsForRole(role: UserRole): List<NavTab> = when (role) {
        UserRole.STUDENT -> listOf(
            NavTab("Home", R.drawable.ic_home),
            NavTab("Stages", R.drawable.ic_stages),
            NavTab("Classes", R.drawable.ic_classrooms),
            NavTab("Profile", R.drawable.ic_profile)
        )
        UserRole.FACULTY -> listOf(
            NavTab("Home", R.drawable.ic_home),
            NavTab("Classes", R.drawable.ic_classrooms),
            NavTab("Students", R.drawable.ic_profile),
            NavTab("Schedule", R.drawable.ic_stages)
        )
        UserRole.HOD -> listOf(
            NavTab("Home", R.drawable.ic_home),
            NavTab("Faculty", R.drawable.ic_profile),
            NavTab("Curriculum", R.drawable.ic_courses),
            NavTab("Approvals", R.drawable.ic_stages)
        )
        UserRole.AI_ADMIN -> listOf(
            NavTab("Models", R.drawable.ic_ai_spark),
            NavTab("Routing", R.drawable.ic_stages),
            NavTab("Telemetry", R.drawable.ic_classrooms),
            NavTab("Studio", R.drawable.ic_home)
        )
    }

    /**
     * Inflates the 4 tab items ONCE per role session so their measured bounds stay valid
     * during [NavLens] droplet glides (fixes the zero-width layout teleportation bug).
     */
    private fun buildBottomNavTabs(session: UserSession) {
        val tabRow = binding.liquidNavPillContainer.tabRow
        if (renderedRole == session.role && tabRow.childCount > 0) {
            updateNavSelectionVisuals(selectedTabIndex, hoveredIdx = -1)
            binding.liquidNavPillContainer.snapToTab(selectedTabIndex)
            return
        }
        renderedRole = session.role
        val tabs = tabsForRole(session.role)
        tabRow.removeAllViews()

        tabs.forEachIndexed { index, tab ->
            val itemView = LayoutInflater.from(this)
                .inflate(R.layout.item_nav_tab, tabRow, false)
            val icon = itemView.findViewById<ImageView>(R.id.ivNavIcon)
            val label = itemView.findViewById<TextView>(R.id.tvNavLabel)

            icon.setImageResource(tab.iconRes)
            label.text = tab.label

            itemView.setOnClickListener {
                selectTabWithLiquidMotion(session, index, fromDragX = null)
            }
            tabRow.addView(itemView)
        }

        updateNavSelectionVisuals(selectedTabIndex, hoveredIdx = -1)
        tabRow.post {
            binding.liquidNavPillContainer.snapToTab(selectedTabIndex)
        }
    }

    private fun selectTabWithLiquidMotion(session: UserSession, targetIndex: Int, fromDragX: Float?) {
        val tabRow = binding.liquidNavPillContainer.tabRow
        val targetView = tabRow.getChildAt(targetIndex) ?: return
        val changed = targetIndex != selectedTabIndex
        val prevView = tabRow.getChildAt(selectedTabIndex)
        val startX = fromDragX ?: if (prevView != null && prevView.width > 0) {
            NavLens.centreInBar(prevView, binding.navGlassContainer)
        } else {
            NavLens.centreInBar(targetView, binding.navGlassContainer)
        }

        selectedTabIndex = targetIndex
        updateNavSelectionVisuals(targetIndex, hoveredIdx = -1)

        if (!changed && fromDragX == null) {
            // Subtle tactile tap jiggle on active tab
            NavLens.jiggle(binding.navGlassContainer, 0)
            return
        }

        binding.liquidNavPillContainer.setHiddenForLens(true)
        binding.navLens.play(
            barView = binding.navGlassContainer,
            fromX = startX,
            to = targetView,
            grown = fromDragX != null
        ) {
            binding.liquidNavPillContainer.snapToTab(targetIndex)
            binding.liquidNavPillContainer.setHiddenForLens(false)
        }

        if (changed) {
            openTab(session, targetIndex)
        }
    }

    private fun updateNavSelectionVisuals(activeIdx: Int, hoveredIdx: Int) {
        val tabRow = binding.liquidNavPillContainer.tabRow
        val isNeu2 = ThemeManager.isNeumorphism2Dark(this)
        val activeColor = if (isNeu2) {
            Neumorph2Tokens.CYAN_BRIGHT
        } else {
            ContextCompat.getColor(this, com.edusync.core.designsystem.R.color.edusync_accent)
        }
        val inactiveColor = if (isNeu2) {
            Neumorph2Tokens.NAV_INACTIVE
        } else {
            ContextCompat.getColor(this, com.edusync.core.designsystem.R.color.meetube_nav_inactive)
        }
        val highlightIdx = if (hoveredIdx >= 0) hoveredIdx else activeIdx

        for (i in 0 until tabRow.childCount) {
            val child = tabRow.getChildAt(i) ?: continue
            val icon = child.findViewById<ImageView>(R.id.ivNavIcon) ?: continue
            val label = child.findViewById<TextView>(R.id.tvNavLabel) ?: continue
            val isFocused = i == highlightIdx
            val tint = if (isFocused) activeColor else inactiveColor
            icon.setColorFilter(tint)
            label.setTextColor(tint)

            val targetScale = if (isFocused) 1.09f else 1.0f
            icon.animate()
                .scaleX(targetScale)
                .scaleY(targetScale)
                .setDuration(180L)
                .setInterpolator(Motion.EMPHASIZED_DECELERATE)
                .start()
        }
    }

    private var navDownX = Float.NaN
    private var navDragging = false
    private var navDragOverIndex = -1

    private var scrollLastX = Float.NaN
    private var scrollLastY = Float.NaN
    private var scrollAccumY = 0f
    private var isBottomDockHidden = false

    private fun setBottomDockHidden(hidden: Boolean, animate: Boolean = true) {
        val dock = binding.bottomDockRow
        if (dock.visibility != View.VISIBLE) {
            isBottomDockHidden = false
            dock.translationY = 0f
            dock.alpha = 1f
            dock.scaleX = 1f
            dock.scaleY = 1f
            return
        }
        if (isBottomDockHidden == hidden && animate) return
        isBottomDockHidden = hidden
        if (hidden) {
            binding.navLens.dismiss()
            binding.liquidNavPillContainer.setHiddenForLens(false)
        }
        val lp = dock.layoutParams as? ViewGroup.MarginLayoutParams
        val bottomMargin = lp?.bottomMargin ?: 0
        val hideOffset = (dock.height.takeIf { it > 0 } ?: (72 * resources.displayMetrics.density).toInt()) +
            bottomMargin + 26f * resources.displayMetrics.density
        val targetY = if (hidden) hideOffset else 0f
        val targetAlpha = if (hidden) 0f else 1f
        val targetScale = if (hidden) 0.92f else 1f

        dock.animate().cancel()
        if (!animate) {
            dock.translationY = targetY
            dock.alpha = targetAlpha
            dock.scaleX = targetScale
            dock.scaleY = targetScale
            return
        }
        dock.animate()
            .translationY(targetY)
            .alpha(targetAlpha)
            .scaleX(targetScale)
            .scaleY(targetScale)
            .setDuration(if (hidden) 230L else 300L)
            .setInterpolator(
                if (hidden) android.view.animation.AccelerateInterpolator(1.25f)
                else android.view.animation.OvershootInterpolator(0.75f)
            )
            .start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        Haptics.onTouch(binding.rootContainer, ev)
        val bar = binding.navGlassContainer
        val tabRow = binding.liquidNavPillContainer.tabRow
        if (binding.bottomDockRow.visibility == View.VISIBLE && bar.visibility == View.VISIBLE) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    navDragging = false
                    val loc = IntArray(2)
                    bar.getLocationOnScreen(loc)
                    val inside = !isBottomDockHidden &&
                        ev.rawX >= loc[0] && ev.rawX <= loc[0] + bar.width &&
                        ev.rawY >= loc[1] && ev.rawY <= loc[1] + bar.height
                    navDownX = if (inside) ev.rawX else Float.NaN
                    scrollLastX = if (inside) Float.NaN else ev.rawX
                    scrollLastY = if (inside) Float.NaN else ev.rawY
                    scrollAccumY = 0f
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!navDownX.isNaN() && !navDragging &&
                        abs(ev.rawX - navDownX) >= ViewConfiguration.get(this).scaledTouchSlop
                    ) {
                        navDragging = true
                        navDragOverIndex = selectedTabIndex
                        binding.liquidNavPillContainer.setHiddenForLens(true)
                    }
                    if (navDragging) {
                        val loc = IntArray(2)
                        bar.getLocationOnScreen(loc)
                        val xInBar = ev.rawX - loc[0]
                        var nearestIdx = selectedTabIndex
                        var bestDist = Float.MAX_VALUE
                        for (i in 0 until tabRow.childCount) {
                            val tab = tabRow.getChildAt(i)
                            val cx = NavLens.centreInBar(tab, bar)
                            val d = abs(cx - xInBar)
                            if (d < bestDist) {
                                bestDist = d
                                nearestIdx = i
                            }
                        }
                        if (nearestIdx != navDragOverIndex) {
                            navDragOverIndex = nearestIdx
                            Haptics.nav(bar, dragging = true)
                            updateNavSelectionVisuals(selectedTabIndex, hoveredIdx = nearestIdx)
                        }
                        val tab = tabRow.getChildAt(nearestIdx)
                        if (tab != null) {
                            binding.navLens.follow(bar, tab, xInBar)
                        }
                        return true
                    } else if (!scrollLastY.isNaN()) {
                        val dx = ev.rawX - scrollLastX
                        val dy = ev.rawY - scrollLastY
                        scrollLastX = ev.rawX
                        scrollLastY = ev.rawY
                        if (abs(dy) > abs(dx)) {
                            if ((dy < 0f && scrollAccumY > 0f) || (dy > 0f && scrollAccumY < 0f)) {
                                scrollAccumY = 0f
                            }
                            scrollAccumY += dy
                            val density = resources.displayMetrics.density
                            if (scrollAccumY < -36f * density) {
                                if (canActiveFragmentScrollVertically()) {
                                    setBottomDockHidden(hidden = true, animate = true)
                                }
                                scrollAccumY = 0f
                            } else if (scrollAccumY > 14f * density) {
                                setBottomDockHidden(hidden = false, animate = true)
                                scrollAccumY = 0f
                            }
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    scrollLastX = Float.NaN
                    scrollLastY = Float.NaN
                    scrollAccumY = 0f
                    if (navDragging) {
                        val loc = IntArray(2)
                        bar.getLocationOnScreen(loc)
                        val xInBar = (ev.rawX - loc[0]).coerceIn(0f, bar.width.toFloat())
                        val targetIdx = navDragOverIndex.coerceIn(0, (tabRow.childCount - 1).coerceAtLeast(0))
                        val session = SessionRepository.session.value
                        if (session != null) {
                            selectTabWithLiquidMotion(session, targetIdx, fromDragX = xInBar)
                        } else {
                            binding.liquidNavPillContainer.setHiddenForLens(false)
                        }
                        navDragging = false
                        navDownX = Float.NaN
                        return true
                    }
                    navDownX = Float.NaN
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun openTab(session: UserSession, index: Int) {
        setBottomDockHidden(hidden = false, animate = true)
        updateScrollReactiveTopBar(0f, null)
        val fragment: Fragment = when (session.role) {
            UserRole.STUDENT -> when (index) {
                0 -> StudentHomeFragment()
                1 -> StagesFragment()
                2 -> ClassroomsFragment()
                else -> ProfileFragment()
            }
            UserRole.FACULTY -> when (index) {
                0 -> FacultyDashboardFragment()
                1 -> FacultyClassroomsFragment()
                2 -> FacultyStudentsFragment()
                else -> FacultyScheduleFragment()
            }
            UserRole.HOD -> when (index) {
                0 -> HodDashboardFragment()
                1 -> HodFacultyFragment()
                2 -> HodCurriculumFragment()
                else -> HodApprovalsFragment()
            }
            UserRole.AI_ADMIN -> when (index) {
                0 -> AiAdminModelsFragment()
                1 -> AiAdminRoutingFragment()
                2 -> AiAdminTelemetryFragment()
                else -> AiAdminStudioFragment()
            }
        }
        syncTopBarForFragment(fragment)
        commitFluidPage(
            fragment = fragment,
            clearBackStack = true
        )
    }

    private fun canActiveFragmentScrollVertically(): Boolean {
        val root = supportFragmentManager.findFragmentById(R.id.fragmentContainer)?.view ?: return false
        return hasVerticallyScrollableDescendant(root)
    }

    private fun hasVerticallyScrollableDescendant(view: View): Boolean {
        if ((view is ScrollView || view is NestedScrollView || view is RecyclerView) &&
            (view.canScrollVertically(1) || view.canScrollVertically(-1))
        ) {
            return true
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (hasVerticallyScrollableDescendant(view.getChildAt(i))) return true
            }
        }
        return false
    }

    private fun scrollKeyFor(fragment: Fragment): String {
        val args = fragment.arguments
        val idPart = args?.getString("arg_id")
            ?: args?.getString("classroom_id")
            ?: args?.getString("mode")
            ?: args?.getString("arg_mode")
            ?: ""
        val diffPart = args?.getString("difficulty")
            ?: args?.getString("arg_difficulty")
            ?: ""
        return buildString {
            append(fragment.javaClass.name)
            if (idPart.isNotBlank()) append(':').append(idPart)
            if (diffPart.isNotBlank()) append(':').append(diffPart)
        }
    }

    private fun initialsFor(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "ES"
        }
    }

    companion object {
        private const val KEY_SELECTED_TAB = "edusync_selected_tab"
        private const val TOP_BAR_BASE_RGB = 0x06080E
        private const val TOP_BAR_REST_ALPHA = 0x1A
        private const val TOP_BAR_SCROLLED_ALPHA = 0x55
        private const val TOP_BAR_REST_TINT = (TOP_BAR_REST_ALPHA shl 24) or TOP_BAR_BASE_RGB
        private const val TOP_BAR_REST_FROST = 0.18f
        private const val SPLASH_REVEAL_START_SCALE = 1.02f
    }
}
