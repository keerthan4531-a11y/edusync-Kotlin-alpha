# EduSync R8 / ProGuard Rules (Safe Release Shrinking)

# Preserve custom views & XML-inflated designsystem views
-keep public class com.edusync.core.designsystem.** extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Preserve Fragments & Activities referenced by navigation/layouts
-keep class * extends androidx.fragment.app.Fragment { *; }
-keep class com.edusync.mobile.EduSyncApp { *; }
-keep class com.edusync.mobile.MainActivity { *; }

# Preserve ViewBinding classes
-keep class * implements androidx.viewbinding.ViewBinding {
    public static ** inflate(...);
    public static ** bind(...);
}

# Preserve enums used with valueOf() in preferences & UI engine
-keepclassmembers enum com.edusync.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve Kotlin metadata & data models
-keep class com.edusync.core.model.** { *; }
-dontwarn kotlin.Metadata
-dontwarn kotlinx.coroutines.**

# Aggressive safe APK size compression (R8 Full Mode)
-allowaccessmodification
-repackageclasses ''
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNull(java.lang.Object);
    public static void checkNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
}

