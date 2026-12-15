package com.edusync.feature.stage2.boss

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.feature.stage2.databinding.FragmentBossBattleBinding
import kotlinx.coroutines.launch

class BossBattleFragment : Fragment() {

    private var _binding: FragmentBossBattleBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBossBattleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackBoss)
        binding.btnFightBoss.setOnClickListener {
            val code = binding.etBossCode.text?.toString().orEmpty()
            binding.tvBossOutput.text = "Launching boss attack..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub("python", code)
                if (_binding == null) return@launch
                binding.tvBossOutput.text = "Boss Attack: ${res.statusText}"
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
