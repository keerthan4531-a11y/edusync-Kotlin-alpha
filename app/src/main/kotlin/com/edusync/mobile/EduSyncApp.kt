package com.edusync.mobile

import android.app.Application
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.ai.MultiTierAiGateway
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine

class EduSyncApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AdaptiveUiEngine.init(this)
        ThemeManager.applySavedTheme(this)
        AiServiceLocator.gateway = MultiTierAiGateway()
        val hodPrefs = getSharedPreferences("edusync_hod_store", MODE_PRIVATE)
        HodRepository.attachStore(
            load = { hodPrefs.getString("snapshot", null) },
            save = { snapshot -> hodPrefs.edit().putString("snapshot", snapshot).apply() }
        )
    }
}
