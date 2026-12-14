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
        val aiAdminPrefs = getSharedPreferences("edusync_ai_admin_store", MODE_PRIVATE)
        AiAdminRepository.attachStore(
            load = { aiAdminPrefs.getString("snapshot", null) },
            save = { snapshot -> aiAdminPrefs.edit().putString("snapshot", snapshot).apply() }
        )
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
        val sessionPrefs = getSharedPreferences("edusync_session_store", MODE_PRIVATE)
        SessionRepository.attachStore(
            load = { sessionPrefs.getString("snapshot", null) },
            save = { snapshot -> sessionPrefs.edit().putString("snapshot", snapshot).apply() }
        )
        val studentPrefs = getSharedPreferences("edusync_student_store", MODE_PRIVATE)
        StudentRepository.attachStore(
            load = { studentPrefs.getString("snapshot", null) },
            save = { snapshot -> studentPrefs.edit().putString("snapshot", snapshot).apply() }
        )
        val classroomPrefs = getSharedPreferences("edusync_classroom_store", MODE_PRIVATE)
        ClassroomRepository.attachStore(
            load = { classroomPrefs.getString("snapshot", null) },
            save = { snapshot -> classroomPrefs.edit().putString("snapshot", snapshot).apply() }
        )
        val mailPrefs = getSharedPreferences("edusync_mail_store", MODE_PRIVATE)
        MailAndNotifRepository.attachStore(
            load = { mailPrefs.getString("snapshot", null) },
            save = { snapshot -> mailPrefs.edit().putString("snapshot", snapshot).apply() }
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
