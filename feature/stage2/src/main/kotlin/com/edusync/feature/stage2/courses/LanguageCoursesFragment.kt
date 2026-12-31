package com.edusync.feature.stage2.courses

import android.animation.ObjectAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.ConfettiBurstView
import com.edusync.core.designsystem.UIengine.ScreenStateRenderer
import com.edusync.core.designsystem.UIengine.ScreenUiState
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.CourseModuleTopic
import com.edusync.core.model.LanguageCourse
import com.edusync.feature.stage2.databinding.FragmentLanguageCoursesBinding
import com.edusync.feature.stage2.databinding.ItemCourseModuleBinding
import kotlinx.coroutines.launch

/**
 * Clean Stage 2 -> Courses screen.
 *
 * - Unified single top bar (`<` | `Courses`) with zero redundant eyebrow/heading/subtitle.
 * - Clean 3-segment switcher (`C` | `C++` | `Python`) restoring the selected tab on Back.
 * - Polished overview card with XP pill metadata (zero `•` dots), slim animated progress bar,
 *   and `Continue ›` / `Start Course ›` action.
 * - Numbered module cards (`01`, `02`, ...) with crisp white titles, comma-separated topics,
 *   and right-aligned `Done ✓` / `Start ›` pills.
 * - Tapping any module opens its focused Module Detail view with code snippet, idempotent
 *   `Mark Complete`, and `Next Module ›`. Returning via Back restores exact tab & `scrollY`.
 */
class LanguageCoursesFragment : Fragment() {

    private var _binding: FragmentLanguageCoursesBinding? = null
    private val binding get() = _binding!!

    private var selectedCourseId = Stage2Repository.selectedCourseTabId
    private var inDetail = false
    private var activeModuleId: String? = null
    private var listScrollY = 0
    private var isCompleting = false
    private var isInitialLoadInFlight = false
    private var hasLoadError = false
    private var progressAnimator: ObjectAnimator? = null
    private var lastCourseProgressKey: String = ""

    private val detailBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (inDetail) {
                returnToList()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLanguageCoursesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackCourses,
            minBottomDp = 164
        )
        binding.btnBackCourses.setOnClickListener {
            if (inDetail) returnToList() else parentFragmentManager.popBackStack()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, detailBackCallback)

        binding.coursesEmptyState.configure(
            badge = "",
            title = "No courses available",
            subtitle = "Check back later for updated language tracks."
        )

        binding.tabCourseC.setOnClickListener { selectCourse("c") }
        binding.tabCourseCpp.setOnClickListener { selectCourse("cpp") }
        binding.tabCoursePy.setOnClickListener { selectCourse("python") }
        binding.btnRetryCourses.setOnClickListener { loadCourses(forceSkeleton = true) }

        binding.btnMarkModuleComplete.setOnClickListener {
            val mid = activeModuleId ?: return@setOnClickListener
            if (!isCompleting) markModuleDone(selectedCourseId, mid)
        }

        selectedCourseId = Stage2Repository.selectedCourseTabId.ifBlank { "c" }
        showDetailChrome(false)
        applyTabHighlight(selectedCourseId)

        val cached = Stage2Repository.courses.value
        if (cached.isNotEmpty()) {
            renderCourse(cached, animateProgress = false)
        }
        loadCourses(forceSkeleton = cached.isEmpty())

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage2Repository.courses.collect { list ->
                    if (_binding == null) return@collect
                    if (!inDetail && (!isInitialLoadInFlight || list.isNotEmpty())) {
                        renderCourse(list, animateProgress = false)
                    } else if (inDetail) {
                        val course = list.find { it.id == selectedCourseId }
                        val mod = course?.modules?.find { it.id == activeModuleId }
                        if (course != null && mod != null) bindModuleDetail(course, mod)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        showDetailChrome(inDetail)
    }

    private fun loadCourses(forceSkeleton: Boolean) {
        if (forceSkeleton) {
            isInitialLoadInFlight = true
            hasLoadError = false
            ScreenStateRenderer.apply(
                state = ScreenUiState.Loading,
                loadingView = binding.coursesSkeleton.root,
                emptyView = binding.coursesEmptyState,
                errorView = binding.coursesErrorCard,
                contentView = binding.coursesContentContainer
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.syncCourses()
            if (_binding == null || !isAdded) return@launch
            isInitialLoadInFlight = false
            res.onSuccess { list ->
                hasLoadError = false
                if (!inDetail) renderCourse(list, animateProgress = false)
            }.onFailure {
                hasLoadError = Stage2Repository.courses.value.isEmpty()
                if (!inDetail) renderCourse(Stage2Repository.courses.value, animateProgress = false)
            }
        }
    }

    private fun selectCourse(id: String) {
        if (id == selectedCourseId) return
        Haptics.nav(binding.courseTabsRow, dragging = false)
        selectedCourseId = id
        Stage2Repository.selectedCourseTabId = id
        applyTabHighlight(id)
        renderCourse(Stage2Repository.courses.value, animateProgress = true)
    }

    private fun applyTabHighlight(id: String) {
        val b = _binding ?: return
        val ctx = context ?: return
        val inactiveColor = Color.parseColor("#CBD5E1")
        val onInverse = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)

        listOf(
            b.tabCourseC to "c",
            b.tabCourseCpp to "cpp",
            b.tabCoursePy to "python"
        ).forEach { (tab, key) ->
            val selected = key == id
            tab.setBackgroundResource(
                if (selected) DesignR.drawable.bg_primary_pill else android.R.color.transparent
            )
            tab.setTextColor(if (selected) onInverse else inactiveColor)
        }
    }

    private fun renderCourse(courses: List<LanguageCourse>, animateProgress: Boolean) {
        val b = _binding ?: return
        val ctx = context ?: return

        val course = courses.find { it.id == selectedCourseId } ?: courses.firstOrNull()
        val state = when {
            isInitialLoadInFlight && courses.isEmpty() -> ScreenUiState.Loading
            hasLoadError && courses.isEmpty() -> ScreenUiState.Error("Couldn't load courses.")
            course == null -> ScreenUiState.Empty
            else -> ScreenUiState.Success(course)
        }
        ScreenStateRenderer.apply(
            state = state,
            loadingView = b.coursesSkeleton.root,
            emptyView = b.coursesEmptyState,
            errorView = b.coursesErrorCard,
            contentView = b.coursesContentContainer
        )
        if (state !is ScreenUiState.Success || course == null) return

        val green = Color.parseColor("#22C55E")
        val greenTint = ColorUtils.setAlphaComponent(green, 34)
        val accent = ContextCompat.getColor(ctx, DesignR.color.edusync_accent)
        val total = course.modules.size.coerceAtLeast(1)
        val doneCount = course.modules.count { it.completed }
        val pct = (doneCount * 100) / total
        val allDone = doneCount == course.modules.size && course.modules.isNotEmpty()

        b.tvCourseOverviewTitle.text = course.title
        b.tvCourseOverviewDesc.text = course.description
        b.tvCourseLevelPill.text = course.difficulty
        b.tvCourseDurationPill.text = course.duration
        b.tvCourseXpPill.text = "${course.totalCredits} XP"

        b.tvCourseDonePill.text = "$doneCount / ${course.modules.size} Done"
        b.tvCourseDonePill.setTextColor(if (allDone) green else accent)
        b.tvCourseDonePill.background = pillDrawable(
            if (allDone) greenTint else ColorUtils.setAlphaComponent(accent, 32)
        )

        val progressColor = if (allDone) green else accent
        b.pbCourseProgress.progressTintList = ColorStateList.valueOf(progressColor)
        b.tvCoursePercent.text = "$pct%"
        b.tvCoursePercent.setTextColor(if (allDone) green else Color.parseColor("#CBD5E1"))

        val targetKey = "${course.id}:$pct"
        progressAnimator?.cancel()
        if (animateProgress || (lastCourseProgressKey.startsWith("${course.id}:") && lastCourseProgressKey != targetKey)) {
            progressAnimator = ObjectAnimator.ofInt(b.pbCourseProgress, "progress", b.pbCourseProgress.progress, pct).apply {
                duration = 380L
                interpolator = DecelerateInterpolator()
                start()
            }
        } else {
            b.pbCourseProgress.progress = pct
        }
        lastCourseProgressKey = targetKey

        val nextIncomplete = course.modules.firstOrNull { !it.completed }
        if (allDone) {
            b.btnContinueCourse.text = "Review Course  ›"
            b.btnContinueCourse.setOnClickListener {
                course.modules.firstOrNull()?.let { openModuleDetail(course, it) }
            }
        } else if (doneCount > 0 && nextIncomplete != null) {
            b.btnContinueCourse.text = "Continue  ›"
            b.btnContinueCourse.setOnClickListener { openModuleDetail(course, nextIncomplete) }
        } else if (nextIncomplete != null) {
            b.btnContinueCourse.text = "Start Course  ›"
            b.btnContinueCourse.setOnClickListener { openModuleDetail(course, nextIncomplete) }
        }

        val container = b.coursesContainer
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)

        course.modules.forEachIndexed { idx, mod ->
            val card = ItemCourseModuleBinding.inflate(inflater, container, false)
            val indexLabel = "%02d".format(idx + 1)
            card.tvModuleIndex.text = indexLabel
            card.tvModuleTitle.text = mod.title
            card.tvModuleTopics.text = mod.topics.joinToString(", ")

            if (mod.completed) {
                card.tvModuleIndex.setTextColor(green)
                card.tvModuleIndex.background = pillDrawable(greenTint)
                card.tvModuleStatus.text = "Done ✓"
                card.tvModuleStatus.setTextColor(green)
                card.tvModuleStatus.background = pillDrawable(greenTint)
            } else {
                card.tvModuleIndex.setTextColor(Color.parseColor("#E2E8F0"))
                card.tvModuleIndex.background = pillDrawable(Color.parseColor("#1AFFFFFF"))
                card.tvModuleStatus.text = "Start  ›"
                card.tvModuleStatus.setTextColor(accent)
                card.tvModuleStatus.background = pillDrawable(ColorUtils.setAlphaComponent(accent, 32))
            }

            card.root.setOnClickListener {
                openModuleDetail(course, mod)
            }
            container.addView(card.root)
        }
    }

    private fun openModuleDetail(course: LanguageCourse, module: CourseModuleTopic) {
        val b = _binding ?: return
        if (!inDetail) {
            listScrollY = b.scrollCourses.scrollY
        }
        activeModuleId = module.id
        bindModuleDetail(course, module)
        showDetailChrome(true)
        b.scrollCourses.post { _binding?.scrollCourses?.scrollTo(0, 0) }
    }

    private fun bindModuleDetail(course: LanguageCourse, module: CourseModuleTopic) {
        val b = _binding ?: return
        val ctx = context ?: return
        val green = Color.parseColor("#22C55E")
        val greenTint = ColorUtils.setAlphaComponent(green, 38)
        val idx = course.modules.indexOfFirst { it.id == module.id }.coerceAtLeast(0)
        val ext = when (course.id) {
            "cpp" -> "cpp"
            "python" -> "py"
            else -> "c"
        }

        b.tvDetailIndexPill.text = "MODULE %02d".format(idx + 1)
        b.tvDetailXpPill.text = "+${module.credits} XP"
        b.tvDetailTitle.text = module.title
        b.tvDetailTopics.text = module.topics.joinToString(", ")
        b.tvDetailSummary.text = module.summary.ifBlank {
            "Explore the core concepts of ${module.title} and practice the example below."
        }
        b.tvDetailCodeLabel.text = "example.$ext"
        b.tvDetailCode.text = module.codeSnippet.ifBlank {
            "// Practice ${module.title} inside the Playground."
        }

        if (module.completed) {
            b.btnMarkModuleComplete.background = pillDrawable(greenTint)
            b.tvMarkCompleteLabel.text = "Completed ✓"
            b.tvMarkCompleteLabel.setTextColor(green)
        } else {
            b.btnMarkModuleComplete.setBackgroundResource(DesignR.drawable.bg_primary_pill)
            b.tvMarkCompleteLabel.text = "Mark Complete"
            b.tvMarkCompleteLabel.setTextColor(
                ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
            )
        }

        val nextMod = course.modules.getOrNull(idx + 1)
        if (nextMod != null) {
            b.btnNextModule.visibility = View.VISIBLE
            b.btnNextModule.text = "Next Module  ›"
            b.btnNextModule.setOnClickListener {
                val freshCourse = Stage2Repository.courses.value.find { it.id == course.id } ?: course
                val freshNext = freshCourse.modules.getOrNull(idx + 1) ?: nextMod
                openModuleDetail(freshCourse, freshNext)
            }
        } else {
            b.btnNextModule.visibility = View.VISIBLE
            b.btnNextModule.text = "All Modules"
            b.btnNextModule.setOnClickListener { returnToList() }
        }
    }

    private fun markModuleDone(courseId: String, moduleId: String) {
        val b = _binding ?: return
        val current = Stage2Repository.courses.value
            .find { it.id == courseId }
            ?.modules
            ?.find { it.id == moduleId } ?: return
        if (current.completed) {
            GlassToast.show(requireContext(), "Module already completed.")
            return
        }

        isCompleting = true
        b.btnMarkModuleComplete.isEnabled = false
        b.pbMarkComplete.visibility = View.VISIBLE
        b.tvMarkCompleteLabel.text = "Saving..."

        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage2Repository.completeCourseModule(courseId, moduleId)
            if (_binding == null || !isAdded) return@launch
            isCompleting = false
            binding.btnMarkModuleComplete.isEnabled = true
            binding.pbMarkComplete.visibility = View.GONE

            val course = Stage2Repository.courses.value.find { it.id == courseId }
            val mod = course?.modules?.find { it.id == moduleId }
            if (course != null && mod != null) bindModuleDetail(course, mod)

            if (res.xpAwarded > 0) {
                Haptics.confirm(binding.btnMarkModuleComplete)
                ConfettiBurstView.trigger(binding.btnMarkModuleComplete)
                GlassToast.show(requireContext(), "+${res.xpAwarded} XP earned!")
            } else {
                GlassToast.show(requireContext(), "Module completed!")
            }
        }
    }

    private fun returnToList() {
        val b = _binding ?: return
        activeModuleId = null
        showDetailChrome(false)
        renderCourse(Stage2Repository.courses.value, animateProgress = false)
        val restoreY = listScrollY
        b.scrollCourses.post { _binding?.scrollCourses?.scrollTo(0, restoreY) }
    }

    private fun showDetailChrome(detail: Boolean) {
        inDetail = detail
        val b = _binding ?: return
        b.coursesListSection.visibility = if (detail) View.GONE else View.VISIBLE
        b.courseDetailSection.visibility = if (detail) View.VISIBLE else View.GONE
        detailBackCallback.isEnabled = detail

        val title = if (detail) {
            val course = Stage2Repository.courses.value.find { it.id == selectedCourseId }
            course?.modules?.find { it.id == activeModuleId }?.title ?: "Courses"
        } else {
            "Courses"
        }
        setGlobalTopBarTitle(title)
    }

    private fun setGlobalTopBarTitle(title: String) {
        val act = activity ?: return
        val id = act.resources.getIdentifier("tvBrandTitle", "id", act.packageName)
        if (id != 0) {
            act.findViewById<TextView>(id)?.text = title
        }
    }

    private fun pillDrawable(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(color)
    }

    override fun onDestroyView() {
        progressAnimator?.cancel()
        progressAnimator = null
        super.onDestroyView()
        _binding = null
    }
}
