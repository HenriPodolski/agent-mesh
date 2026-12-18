# Agent Mesh R8 / ProGuard Keep Rules

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.webjected.agentmesh.**$$serializer { *; }
-keepclassmembers class com.webjected.agentmesh.** {
    *** Companion;
}
-keepclasseswithmembers class com.webjected.agentmesh.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room & WorkManager workers constructed via HiltWorkerFactory
-keep class com.webjected.agentmesh.data.worker.** { *; }
-keep class com.webjected.agentmesh.data.local.llm.ModelDownloadWorker { *; }
-keep class com.webjected.agentmesh.data.export.AutoBackupWorker { *; }

# Google Play Billing Library
-keep class com.android.vending.billing.**

# LiteRT-LM JNI bindings
-keep class com.google.ai.edge.litertlm.** { *; }

# PDFBox-Android font/encoding resources loaded via reflection
-dontwarn org.bouncycastle.**
-dontwarn org.apache.fontbox.**
-dontwarn com.tom_roush.pdfbox.**
