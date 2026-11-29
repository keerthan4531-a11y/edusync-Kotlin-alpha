package com.edusync.mobile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.glass.Motion
import com.edusync.core.designsystem.glass.NavLens
import com.edusync.core.model.UserRole
import com.edusync.core.model.UserSession
import com.edusync.feature.faculty.ai.FacultyAiFragment
import com.edusync.feature.faculty.classrooms.FacultyClassroomsFragment
import com.edusync.feature.faculty.dashboard.FacultyDashboardFragment
import com.edusync.feature.faculty.schedule.FacultyScheduleFragment
import com.edusync.feature.faculty.students.FacultyStudentsFragment
import com.edusync.feature.hod.approvals.HodApprovalsFragment
import com.edusync.feature.hod.curriculum.HodCurriculumFragment
import com.edusync.feature.hod.dashboard.HodDashboardFragment
import com.edusync.feature.hod.faculty.HodFacultyFragment
import com.edusync.feature.hod.reports.HodReportsFragment
import com.edusync.feature.student.classrooms.ClassroomsFragment
import com.edusync.feature.student.home.StudentHomeFragment
import com.edusync.feature.student.mail.MailFragment
import com.edusync.feature.student.profile.ProfileFragment
import com.edusync.feature.student.stages.StagesFragment
import com.edusync.mobile.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var selectedTabIndex = 0

    data class NavTab(val label: String, val iconRes: Int)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (ThemeManager.isDarkNeumorphism(this)) {
            binding.rootContainer.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_dark_backdrop)
            binding.glassSource.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_dark_backdrop)
            binding.rootContainer.clipChildren = false
            binding.navGlassContainer.elevation = 0f
        } else if (ThemeManager.isLightNeumorphism(this)) {
            binding.rootContainer.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_light_backdrop)
            binding.glassSource.setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_neu_light_backdrop)
            binding.rootContainer.clipChildren = false
            binding.navGlassContainer.elevation = 0f
        }

        binding.topBarWrapper.setSource(binding.glassSource)
        binding.navGlassContainer.setSource(binding.glassSource)

        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?
                ) {
                    v.post {
                        ThemeManager.applyAppearanceToTree(v)
                        GlassRimHelper.applyToTree(v)
                        applySafeScrollPadding(v)
                    }
                }
            },
            true
        )
        binding.rootContainer.post {
            ThemeManager.applyAppearanceToTree(binding.rootContainer)
            GlassRimHelper.applyToTree(binding.topBarWrapper)
        }

        applyEdgeToEdgeInsets()
        setupTopBarActions()

        supportFragmentManager.addOnBackStackChangedListener {
            setBottomNavHidden(hidden = false, animate = true)
        }

        lifecycleScope.launch {
            SessionRepository.session
                .distinctUntilChangedBy { it?.id to it?.role }
                .collect { session ->
                    if (session == null) {
                        binding.topBarWrapper.visibility = View.GONE
                        binding.navGlassContainer.visibility = View.GONE
                        supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragmentContainer, LoginFragment())
                            .commit()
                    } else {
                        binding.topBarWrapper.visibility = View.VISIBLE
                        binding.navGlassContainer.visibility = View.VISIBLE
                        selectedTabIndex = 0
                        renderBottomNav(session)
                        openTab(session, 0)
                    }
                }
        }
    }

    private var lastSystemTopInset = 0
    private var lastSystemBottomInset = 0

    private fun applyEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            lastSystemTopInset = bars.top
            lastSystemBottomInset = bars.bottom
            binding.topBarWrapper.updatePadding(top = bars.top)
            val params = binding.navGlassContainer.layoutParams as android.widget.FrameLayout.LayoutParams
            val baseBottom = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.meetube_nav_bottom_margin)
            params.bottomMargin = baseBottom + bars.bottom
            binding.navGlassContainer.layoutParams = params

            supportFragmentManager.findFragmentById(R.id.fragmentContainer)?.view?.let { v ->
                applySafeScrollPadding(v)
            }
            insets
        }
    }

    private fun applySafeScrollPadding(fragmentRoot: View) {
        if (binding.topBarWrapper.visibility != View.VISIBLE) return
        val density = resources.displayMetrics.density
        val titleH = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.mobile_title_bar_height)
        val navH = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.meetube_nav_height)
        val navBottom = resources.getDimensionPixelSize(com.edusync.core.designsystem.R.dimen.meetube_nav_bottom_margin)
        val minTopPad = lastSystemTopInset + titleH + (12 * density).toInt()
        val minBottomPad = lastSystemBottomInset + navH + navBottom + (16 * density).toInt()

        if (fragmentRoot.paddingTop > 0 && fragmentRoot.paddingTop < minTopPad) {
            fragmentRoot.updatePadding(top = minTopPad)
        }
        if (fragmentRoot.paddingBottom > 0 && fragmentRoot.paddingBottom < minBottomPad) {
            fragmentRoot.updatePadding(bottom = minBottomPad)
        }
    }

    private fun setupTopBarActions() {
        binding.btnThemeToggle.setOnClickListener {
            val wasDark = ThemeManager.isDarkMode(this)
            ThemeManager.toggleTheme(this)
            val willBeLight = ThemeManager.getUiStyle(this) == ThemeManager.UiStyle.NEUMORPHISM_LIGHT
            if (wasDark && !willBeLight) {
                recreate()
            }
        }
        binding.btnAiAssistant.setOnClickListener {
            AiStubBottomSheet().show(supportFragmentManager, "ai_stub")
        }
        binding.btnLogout.setOnClickListener {
            SessionRepository.signOut()
        }
    }

    private fun tabsForRole(role: UserRole): List<NavTab> = when (role) {
        UserRole.STUDENT -> listOf(
            NavTab("Home", R.drawable.ic_home),
            NavTab("Stages", R.drawable.ic_stages),
            NavTab("Classes", R.drawable.ic_classrooms),
            NavTab("Mail", R.drawable.ic_courses),
            NavTab("Profile", R.drawable.ic_profile)
        )
        UserRole.FACULTY -> listOf(
            NavTab("Home", R.drawable.ic_home),
            NavTab("Classes", R.drawable.ic_classrooms),
            NavTab("Students", R.drawable.ic_profile),
            NavTab("Schedule", R.drawable.ic_stages),
            NavTab("AI", R.drawable.ic_ai_spark)
        )
        UserRole.HOD -> listOf(
            NavTab("Home", R.drawable.ic_home),
            NavTab("Faculty", R.drawable.ic_profile),
            NavTab("Curriculum", R.drawable.ic_courses),
            NavTab("Approvals", R.drawable.ic_stages),
            NavTab("Reports", R.drawable.ic_classrooms)
        )
        UserRole.AI_ADMIN -> listOf(
            NavTab("Models", R.drawable.ic_ai_spark),
            NavTab("Logs", R.drawable.ic_stages),
            NavTab("Config", R.drawable.ic_classrooms),
            NavTab("Test", R.drawable.ic_home)
        )
    }

    private fun renderBottomNav(session: UserSession) {
        val tabs = tabsForRole(session.role)
        binding.floatingNavPill.removeAllViews()
        val activeColor = ContextCompat.getColor(this, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val inactiveColor = ContextCompat.getColor(this, com.edusync.core.designsystem.R.color.meetube_nav_inactive)

        tabs.forEachIndexed { index, tab ->
            val itemView = LayoutInflater.from(this)
                .inflate(R.layout.item_nav_tab, binding.floatingNavPill, false)
            val icon = itemView.findViewById<ImageView>(R.id.ivNavIcon)
            val label = itemView.findViewById<TextView>(R.id.tvNavLabel)

            icon.setImageResource(tab.iconRes)
            label.text = tab.label

            val isSelected = index == selectedTabIndex
            itemView.isSelected = isSelected
            val tint = if (isSelected) activeColor else inactiveColor
            icon.setColorFilter(tint)
            label.setTextColor(tint)

            itemView.setOnClickListener {
                if (selectedTabIndex != index) {
                    val prevView = binding.floatingNavPill.getChildAt(selectedTabIndex)
                    val fromX = if (prevView != null) {
                        NavLens.centreInBar(prevView, binding.navGlassContainer)
                    } else {
                        NavLens.centreInBar(itemView, binding.navGlassContainer)
                    }
                    selectedTabIndex = index
                    renderBottomNav(session)
                    val targetView = binding.floatingNavPill.getChildAt(index) ?: itemView
                    binding.navLens.play(binding.navGlassContainer, fromX, targetView, grown = false) {}
                    openTab(session, index)
                }
            }
            binding.floatingNavPill.addView(itemView)
        }
    }

    private var navDownX = Float.NaN
    private var navDragging = false
    private var navDragOverIndex = -1

    private var scrollLastX = Float.NaN
    private var scrollLastY = Float.NaN
    private var scrollAccumY = 0f
    private var isBottomNavHidden = false

    private fun setBottomNavHidden(hidden: Boolean, animate: Boolean = true) {
        val bar = binding.navGlassContainer
        if (bar.visibility != View.VISIBLE) {
            isBottomNavHidden = false
            bar.translationY = 0f
            bar.alpha = 1f
            return
        }
        if (isBottomNavHidden == hidden && animate) return
        isBottomNavHidden = hidden
        val lp = bar.layoutParams as? android.view.ViewGroup.MarginLayoutParams
        val bottomMargin = lp?.bottomMargin ?: 0
        val hideOffset = (bar.height.takeIf { it > 0 } ?: (72 * resources.displayMetrics.density).toInt()) +
            bottomMargin + 24f * resources.displayMetrics.density
        val targetY = if (hidden) hideOffset else 0f
        val targetAlpha = if (hidden) 0f else 1f

        bar.animate().cancel()
        if (!animate) {
            bar.translationY = targetY
            bar.alpha = targetAlpha
            return
        }
        bar.animate()
            .translationY(targetY)
            .alpha(targetAlpha)
            .setDuration(if (hidden) 220L else 280L)
            .setInterpolator(
                if (hidden) android.view.animation.AccelerateInterpolator(1.2f)
                else android.view.animation.OvershootInterpolator(0.85f)
            )
            .start()
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        Haptics.onTouch(binding.rootContainer, ev)
        val bar = binding.navGlassContainer
        if (bar.visibility == View.VISIBLE) {
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    navDragging = false
                    val loc = IntArray(2)
                    bar.getLocationOnScreen(loc)
                    val inside = !isBottomNavHidden &&
                        ev.rawX >= loc[0] && ev.rawX <= loc[0] + bar.width &&
                        ev.rawY >= loc[1] && ev.rawY <= loc[1] + bar.height
                    navDownX = if (inside) ev.rawX else Float.NaN
                    scrollLastX = if (inside) Float.NaN else ev.rawX
                    scrollLastY = if (inside) Float.NaN else ev.rawY
                    scrollAccumY = 0f
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (!navDownX.isNaN() && !navDragging &&
                        kotlin.math.abs(ev.rawX - navDownX) >= android.view.ViewConfiguration.get(this).scaledTouchSlop
                    ) {
                        navDragging = true
                        navDragOverIndex = selectedTabIndex
                    }
                    if (navDragging) {
                        val loc = IntArray(2)
                        bar.getLocationOnScreen(loc)
                        val xInBar = (ev.rawX - loc[0]).coerceIn(0f, bar.width.toFloat())
                        var nearestIdx = selectedTabIndex
                        var bestDist = Float.MAX_VALUE
                        for (i in 0 until binding.floatingNavPill.childCount) {
                            val tab = binding.floatingNavPill.getChildAt(i)
                            val cx = NavLens.centreInBar(tab, bar)
                            val d = kotlin.math.abs(cx - xInBar)
                            if (d < bestDist) {
                                bestDist = d
                                nearestIdx = i
                            }
                        }
                        navDragOverIndex = nearestIdx
                        val tab = binding.floatingNavPill.getChildAt(nearestIdx)
                        if (tab != null) {
                            binding.navLens.follow(bar, tab, xInBar)
                        }
                        return true
                    } else if (!scrollLastY.isNaN()) {
                        val dx = ev.rawX - scrollLastX
                        val dy = ev.rawY - scrollLastY
                        scrollLastX = ev.rawX
                        scrollLastY = ev.rawY
                        if (kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                            if ((dy < 0f && scrollAccumY > 0f) || (dy > 0f && scrollAccumY < 0f)) {
                                scrollAccumY = 0f
                            }
                            scrollAccumY += dy
                            val density = resources.displayMetrics.density
                            if (scrollAccumY < -24f * density) {
                                setBottomNavHidden(hidden = true, animate = true)
                                scrollAccumY = 0f
                            } else if (scrollAccumY > 14f * density) {
                                setBottomNavHidden(hidden = false, animate = true)
                                scrollAccumY = 0f
                            }
                        }
                    }
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    scrollLastX = Float.NaN
                    scrollLastY = Float.NaN
                    scrollAccumY = 0f
                    if (navDragging) {
                        val loc = IntArray(2)
                        bar.getLocationOnScreen(loc)
                        val xInBar = (ev.rawX - loc[0]).coerceIn(0f, bar.width.toFloat())
                        val targetIdx = navDragOverIndex.coerceIn(0, (binding.floatingNavPill.childCount - 1).coerceAtLeast(0))
                        val targetTab = binding.floatingNavPill.getChildAt(targetIdx)
                        val session = SessionRepository.session.value
                        if (targetTab != null && session != null) {
                            val changed = targetIdx != selectedTabIndex
                            selectedTabIndex = targetIdx
                            renderBottomNav(session)
                            val settledTab = binding.floatingNavPill.getChildAt(targetIdx) ?: targetTab
                            binding.navLens.play(bar, xInBar, settledTab, grown = true) {}
                            if (changed) openTab(session, targetIdx)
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
        setBottomNavHidden(hidden = false, animate = true)
        Motion.frostIn(binding.fragmentContainer)
        supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        val fragment: Fragment = when (session.role) {
            UserRole.STUDENT -> when (index) {
                0 -> StudentHomeFragment()
                1 -> StagesFragment()
                2 -> ClassroomsFragment()
                3 -> MailFragment()
                else -> ProfileFragment()
            }
            UserRole.FACULTY -> when (index) {
                0 -> FacultyDashboardFragment()
                1 -> FacultyClassroomsFragment()
                2 -> FacultyStudentsFragment()
                3 -> FacultyScheduleFragment()
                else -> FacultyAiFragment()
            }
            UserRole.HOD -> when (index) {
                0 -> HodDashboardFragment()
                1 -> HodFacultyFragment()
                2 -> HodCurriculumFragment()
                3 -> HodApprovalsFragment()
                else -> HodReportsFragment()
            }
            else -> {
                val tabName = tabsForRole(session.role).getOrNull(index)?.label ?: "Home"
                DashboardShellFragment.newInstance(tabName)
            }
        }
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }
}
