package com.edusync.mobile

import android.app.Application
import android.content.ComponentCallbacks2
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.ai.MultiTierAiGateway
import com.edusync.core.data.AiAdminRepository
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.HodRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage1Repository
import com.edusync.core.data.Stage2Repository
import com.edusync.core.data.Stage3Repository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.StudentRepository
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
        bindStore("edusync_ai_admin_store", AiAdminRepository::attachStore)
        bindStore("edusync_faculty_store", FacultyRepository::attachStore)
        bindStore("edusync_hod_store", HodRepository::attachStore)
        bindStore("edusync_session_store", SessionRepository::attachStore)
        bindStore("edusync_student_store", StudentRepository::attachStore)
        bindStore("edusync_classroom_store", ClassroomRepository::attachStore)
        bindStore("edusync_mail_store", MailAndNotifRepository::attachStore)
        bindStore("edusync_stage1_store", Stage1Repository::attachStore)
        bindStore("edusync_stage2_store", Stage2Repository::attachStore)
        bindStore("edusync_stage3_store", Stage3Repository::attachStore)
        bindStore("edusync_stage4_store", Stage4Repository::attachStore)
    }

    private fun bindStore(
        prefsName: String,
        attach: (load: () -> String?, save: (String) -> Unit) -> Unit
    ) {
        val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
        attach(
            { prefs.getString("snapshot", null) },
            { snapshot -> prefs.edit().putString("snapshot", snapshot).apply() }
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
