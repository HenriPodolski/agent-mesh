# Agent Mesh R8 / ProGuard Keep Rules

# Kotlinx Serialization (targeted to @Serializable models + generated serializers)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.webjected.agentmesh.**$$serializer { *; }
-keepclassmembers @kotlinx.serialization.Serializable class com.webjected.agentmesh.** {
    *** Companion;
}
-keepclasseswithmembers @kotlinx.serialization.Serializable class com.webjected.agentmesh.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# WorkManager workers looked up by class name in HiltWorkerFactory
-keep class com.webjected.agentmesh.** extends androidx.work.ListenableWorker {
    <init>(...);
}

# Google Play Billing Library
-keep class com.android.vending.billing.**

# LiteRT-LM JNI bindings
-keep class com.google.ai.edge.litertlm.** { *; }

# PDFBox-Android font/encoding resources loaded via reflection
-dontwarn org.bouncycastle.**
-dontwarn org.apache.fontbox.**
-dontwarn com.tom_roush.pdfbox.**
