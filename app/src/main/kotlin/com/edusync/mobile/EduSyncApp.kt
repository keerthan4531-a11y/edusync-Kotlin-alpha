package com.edusync.mobile

import android.app.Application
import android.content.ComponentCallbacks2
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.ai.MultiTierAiGateway
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.AppCacheCleaner

class EduSyncApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AdaptiveUiEngine.init(this)
        AppCacheCleaner.trimForTier(AdaptiveUiEngine.getActiveTier(this))
        AppCacheCleaner.pruneDiskCachesAsync(this)
        ThemeManager.applySavedTheme(this)
        AiServiceLocator.gateway = MultiTierAiGateway()
        val facultyPrefs = getSharedPreferences("edusync_faculty_store", MODE_PRIVATE)
        FacultyRepository.attachStore(
            load = { facultyPrefs.getString("snapshot", null) },
            save = { snapshot -> facultyPrefs.edit().putString("snapshot", snapshot).apply() }
        )
        val hodPrefs = getSharedPreferences("edusync_hod_store", MODE_PRIVATE)
        HodRepository.attachStore(
            load = { hodPrefs.getString("snapshot", null) },
            save = { snapshot -> hodPrefs.edit().putString("snapshot", snapshot).apply() }
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        AppCacheCleaner.trimMemory(this, level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        @Suppress("DEPRECATION")
        AppCacheCleaner.trimMemory(this, ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
    }
}
