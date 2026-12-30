package com.edusync.feature.stage2.hub

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.feature.stage2.arena.CodingArenaFragment
import com.edusync.feature.stage2.battle.CodeBattleFragment
import com.edusync.feature.stage2.boss.BossBattleFragment
import com.edusync.feature.stage2.bughunter.BugHunterFragment
import com.edusync.feature.stage2.coach.CodeCoachFragment
import com.edusync.feature.stage2.courses.LanguageCoursesFragment
import com.edusync.feature.stage2.databinding.FragmentStage2HomeBinding
import com.edusync.feature.stage2.paths.DeveloperPathsFragment
import com.edusync.feature.stage2.playground.CodePlaygroundFragment
import com.edusync.feature.stage2.predictor.OutputPredictorFragment
import com.edusync.feature.stage2.puzzle.CodePuzzleFragment
import com.edusync.feature.stage2.quest.CodeQuestFragment
import com.edusync.feature.stage2.shop.CodingShopFragment

class Stage2HomeFragment : Fragment() {

    private var _binding: FragmentStage2HomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStage2HomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackFromStage2,
            minBottomDp = 144
        )
        binding.cardCodingArena.setOnClickListener { openModule(CodingArenaFragment()) }
        binding.cardCodeQuest.setOnClickListener { openModule(CodeQuestFragment()) }
        binding.cardBugHunter.setOnClickListener { openModule(BugHunterFragment()) }
        binding.cardCodeBattle.setOnClickListener { openModule(CodeBattleFragment()) }
        binding.cardCodePuzzle.setOnClickListener { openModule(CodePuzzleFragment()) }
        binding.cardOutputPredictor.setOnClickListener { openModule(OutputPredictorFragment()) }
        binding.cardBossBattle.setOnClickListener { openModule(BossBattleFragment()) }
        binding.cardLanguageCourses.setOnClickListener { openModule(LanguageCoursesFragment()) }
        binding.cardPlayground.setOnClickListener { openModule(CodePlaygroundFragment()) }
        binding.cardCodeCoach.setOnClickListener { openModule(CodeCoachFragment()) }
        binding.cardDevPaths.setOnClickListener { openModule(DeveloperPathsFragment()) }
        binding.cardCodingShop.setOnClickListener { openModule(CodingShopFragment()) }
    }

    private fun openModule(fragment: Fragment) {
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
