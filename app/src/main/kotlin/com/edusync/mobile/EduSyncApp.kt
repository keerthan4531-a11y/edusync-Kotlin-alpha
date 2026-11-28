package com.edusync.mobile

import android.app.Application
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.ai.MultiTierAiGateway
import com.edusync.core.designsystem.ThemeManager

class EduSyncApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeManager.applySavedTheme(this)
        AiServiceLocator.gateway = MultiTierAiGateway()
    }
}
