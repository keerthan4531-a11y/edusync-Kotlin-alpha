package com.edusync.feature.stage2.playground

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.edusync.core.ai.AiServiceLocator
import com.edusync.feature.stage2.databinding.FragmentCodePlaygroundBinding
import kotlinx.coroutines.launch

class CodePlaygroundFragment : Fragment() {

    private var _binding: FragmentCodePlaygroundBinding? = null
    private val binding get() = _binding!!

    private var lang = "python"
    private var runs = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodePlaygroundBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBackPlayground.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.tabPgPython.setOnClickListener { selectLang("python") }
        binding.tabPgJs.setOnClickListener { selectLang("javascript") }
        binding.tabPgCpp.setOnClickListener { selectLang("cpp") }

        binding.btnRunPlayground.setOnClickListener {
            val code = binding.etPlaygroundCode.text?.toString().orEmpty()
            runs++
            binding.tvPlaygroundRuns.text = "Runs: $runs"
            viewLifecycleOwner.lifecycleScope.launch {
                val res = AiServiceLocator.gateway.executeCodeStub(lang, code)
                binding.tvPlaygroundOutput.text = "Sandbox: ${res.statusText}"
            }
        }

        selectLang("python")
    }

    private fun selectLang(nextLang: String) {
        lang = nextLang
        val ctx = requireContext()
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val onInverse = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_inverse_surface)

        listOf(
            binding.tabPgPython to "python",
            binding.tabPgJs to "javascript",
            binding.tabPgCpp to "cpp"
        ).forEach { (tab, key) ->
            val selected = key == lang
            tab.setBackgroundResource(
                if (selected) com.edusync.core.designsystem.R.drawable.bg_primary_pill
                else com.edusync.core.designsystem.R.drawable.bg_glass_pill
            )
            tab.setTextColor(if (selected) onInverse else onSurface)
        }

        binding.etPlaygroundCode.setText(
            when (lang) {
                "python" -> "print('Hello EduSync Playground!')"
                "javascript" -> "console.log('Hello EduSync Playground!');"
                else -> "#include <iostream>\nusing namespace std;\nint main() {\n    cout << \"Hello world!\" << endl;\n    return 0;\n}"
            }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
