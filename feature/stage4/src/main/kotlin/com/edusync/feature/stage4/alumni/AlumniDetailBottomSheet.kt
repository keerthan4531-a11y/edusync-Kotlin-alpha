package com.edusync.feature.stage4.alumni

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import com.edusync.core.data.Stage4Repository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.stage4.R
import com.edusync.feature.stage4.databinding.BottomSheetAlumniDetailBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Clean dark-glass mentor detail sheet for a real `AlumniMember` (`GET /api/alumni`).
 * Renders strictly real model fields (`name`, `role`, `company`, `batch`, `connected`).
 */
class AlumniDetailBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAlumniDetailBinding? = null
    private val binding get() = _binding!!

    var onConnectionToggled: (() -> Unit)? = null

    override fun onStart() {
        super.onStart()
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAlumniDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { isAdded && view.isAttachedToWindow }

        val args = requireArguments()
        val id = args.getString(ARG_ID).orEmpty()
        val name = args.getString(ARG_NAME).orEmpty()
        val role = args.getString(ARG_ROLE).orEmpty()
        val company = args.getString(ARG_COMPANY).orEmpty()
        val batch = args.getString(ARG_BATCH).orEmpty()
        var connected = args.getBoolean(ARG_CONNECTED, false)

        val density = resources.displayMetrics.density
        binding.tvDetailAlumniAvatar.text = initials(name)
        binding.tvDetailAlumniAvatar.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#2938BDF8"))
            setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#6638BDF8"))
        }

        binding.tvDetailAlumniName.text = name
        if (role.isNotEmpty()) {
            binding.tvDetailAlumniRole.text = role
            binding.tvDetailAlumniRole.visibility = View.VISIBLE
        } else {
            binding.tvDetailAlumniRole.visibility = View.GONE
        }

        if (batch.isNotEmpty()) {
            binding.tvDetailAlumniBatch.text = "Batch $batch"
            binding.tvDetailAlumniBatch.visibility = View.VISIBLE
        } else {
            binding.tvDetailAlumniBatch.visibility = View.GONE
        }

        if (company.isNotEmpty()) {
            binding.tvDetailAlumniCompany.text = company
            binding.tvDetailAlumniCompany.visibility = View.VISIBLE
        } else {
            binding.tvDetailAlumniCompany.visibility = View.GONE
        }

        fun updateConnectUi() {
            binding.tvDetailAlumniConnected.visibility = if (connected) View.VISIBLE else View.GONE
            if (connected) {
                binding.btnDetailAlumniConnect.text = "Connected"
                binding.btnDetailAlumniConnect.setBackgroundResource(R.drawable.bg_s4_chip_unselected)
                binding.btnDetailAlumniConnect.setTextColor(Color.parseColor("#CBD5E1"))
            } else {
                binding.btnDetailAlumniConnect.text = "Connect"
                binding.btnDetailAlumniConnect.setBackgroundResource(R.drawable.bg_s4_cta_white)
                binding.btnDetailAlumniConnect.setTextColor(Color.parseColor("#090D16"))
            }
        }
        updateConnectUi()

        binding.btnDetailAlumniConnect.setOnClickListener {
            Haptics.confirm(it)
            Stage4Repository.toggleAlumniConnect(id)
            connected = !connected
            updateConnectUi()
            onConnectionToggled?.invoke()
            GlassToast.show(
                requireContext(),
                if (connected) "Connected with $name" else "Connection removed"
            )
        }
    }

    override fun onDestroyView() {
        onConnectionToggled = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_ID = "arg_id"
        private const val ARG_NAME = "arg_name"
        private const val ARG_ROLE = "arg_role"
        private const val ARG_COMPANY = "arg_company"
        private const val ARG_BATCH = "arg_batch"
        private const val ARG_CONNECTED = "arg_connected"

        fun newInstance(
            id: String,
            name: String,
            role: String,
            company: String,
            batch: String,
            connected: Boolean
        ) = AlumniDetailBottomSheet().apply {
            arguments = bundleOf(
                ARG_ID to id,
                ARG_NAME to name,
                ARG_ROLE to role,
                ARG_COMPANY to company,
                ARG_BATCH to batch,
                ARG_CONNECTED to connected
            )
        }

        fun initials(name: String): String {
            val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            return when {
                parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
                parts.isNotEmpty() -> parts[0].take(2).uppercase()
                else -> "AL"
            }
        }
    }
}
