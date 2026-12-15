package com.edusync.feature.stage2.battle

import android.os.Bundle
import android.os.CountDownTimer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.feature.stage2.databinding.FragmentCodeBattleBinding
import kotlinx.coroutines.launch

class CodeBattleFragment : Fragment() {

    private var _binding: FragmentCodeBattleBinding? = null
    private val binding get() = _binding!!

    private var timer: CountDownTimer? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodeBattleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackBattle)

        binding.btnStartBattle.setOnClickListener {
            binding.tvBattleOpponent.text = "Matched vs AlgoNinja • Reverse Linked List"
            binding.btnStartBattle.visibility = View.GONE
            binding.etBattleCode.visibility = View.VISIBLE
            binding.btnSubmitBattle.visibility = View.VISIBLE
            startBattleTimer()
        }

        binding.btnSubmitBattle.setOnClickListener {
            val code = binding.etBattleCode.text?.toString()?.trim().orEmpty()
            if (code.isEmpty()) {
                binding.tvBattleResult.visibility = View.VISIBLE
                binding.tvBattleResult.text = "Write your solution before submitting."
                return@setOnClickListener
            }
            binding.btnSubmitBattle.isEnabled = false
            binding.tvBattleResult.visibility = View.VISIBLE
            binding.tvBattleResult.text = "Running battle solution..."
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub("python", code)
                if (_binding == null) return@launch
                binding.btnSubmitBattle.isEnabled = true
                binding.tvBattleResult.visibility = View.VISIBLE
                binding.tvBattleResult.text = "Battle Execution: ${res.statusText}"
            }
        }
    }

    private fun startBattleTimer() {
        timer?.cancel()
        timer = object : CountDownTimer(600_000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secs = (millisUntilFinished / 1000).toInt()
                val m = secs / 60
                val s = secs % 60
                _binding?.tvBattleTimer?.text = String.format("%02d:%02d", m, s)
            }

            override fun onFinish() {
                _binding?.tvBattleTimer?.text = "00:00"
            }
        }.start()
    }

    override fun onDestroyView() {
        timer?.cancel()
        super.onDestroyView()
        _binding = null
    }
}
