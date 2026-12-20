-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
# Native entry points and reflection in ARCore and MediaPipe.
-keep class com.google.ar.core.** { *; }
-keep class com.google.mediapipe.** { *; }
# Preserve the OkHttp platform entry points alongside its consumer rules.
-keep class okhttp3.internal.platform.Platform { *; }
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase
# Kotlin serialization companion lookup and generated serializers.
-keepclassmembers class ** {
    static ** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.framelock.**$$serializer { *; }
-keepnames @kotlinx.serialization.Serializable class com.framelock.**
# Unused MediaPipe graph profiling/template APIs and build-time AutoValue processor references.
-dontwarn com.google.mediapipe.proto.CalculatorProfileProto$CalculatorProfile
-dontwarn com.google.mediapipe.proto.GraphTemplateProto$CalculatorGraphTemplate
-dontwarn javax.lang.model.SourceVersion
-dontwarn javax.lang.model.element.Element
-dontwarn javax.lang.model.element.ElementKind
-dontwarn javax.lang.model.type.TypeMirror
-dontwarn javax.lang.model.type.TypeVisitor
-dontwarn javax.lang.model.util.SimpleTypeVisitor8
