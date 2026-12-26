# Preserve kotlinx.serialization metadata & generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.handsfree.core.**$$serializer { *; }
-keepclassmembers class com.handsfree.core.** {
    *** Companion;
}
-keepclasseswithmembers class com.handsfree.core.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.handsfree.capture.**$$serializer { *; }
-keepclassmembers class com.handsfree.capture.** {
    *** Companion;
}
-keepclasseswithmembers class com.handsfree.capture.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve Android entry points
-keep public class com.handsfree.MainActivity extends androidx.activity.ComponentActivity
-keep public class com.handsfree.exec.UssdExecutorService extends android.accessibilityservice.AccessibilityService
-keep public class com.handsfree.widget.HandsfreeWidgetProvider extends android.appwidget.AppWidgetProvider

# Strip verbose and debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# Preserve SQLCipher native bridge classes
-keep class net.zetetic.** { *; }
-dontwarn net.zetetic.**

