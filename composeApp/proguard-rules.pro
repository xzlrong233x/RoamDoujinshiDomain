# ── 保留注解与泛型签名（kotlinx.serialization / 反射必需）──────────
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature, AnnotationDefault
-keepattributes RuntimeVisibleAnnotations, RuntimeInvisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# 沟槽的优化会破坏字节码导致图片类无法加载
-dontoptimize

# ── 程序入口 ────────────────────────────────────────────────
-keep class com.xlrr.roambendom.MainKt { public static void main(java.lang.String[]); }

# ── JNI：Rust 侧符号名是硬编码的（Java_com_xlrr_roambendom_third_EchRequestRustClass_*）
-keep class com.xlrr.roambendom.third.EchRequestRustClass { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# ── 关键：保留所有接口声明 ─────────────────────────────────
# ProGuard 收缩阶段会把「冗余的直接父接口」从 implements 里删掉，例如
#   JobSupport implements Job, ChildJob, ParentJob  →  implements ChildJob, ParentJob
# 但 Kotlin 对接口默认方法的调用是 invokespecial，JVM 要求目标接口必须是直接父接口，
# 否则启动时报 java.lang.VerifyError: Bad invokespecial instruction:
# interface method reference is in an indirect superinterface。
-keep interface ** { *; }

# ── kotlinx.serialization ───────────────────────────────────
# 序列化器通过 companion.serializer() / $$serializer 反射查找，名字不能被改
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclassmembers class ** { *** Companion; }
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.xlrr.roambendom.**$$serializer { *; }
-keep class kotlinx.serialization.json.** { *; }
-keep class kotlinx.serialization.internal.Platform { *; }
-dontnote kotlinx.serialization.**

# ── ServiceLoader 入口 ──────────────────────────────────────
-keep class io.ktor.client.HttpClientEngineContainer { *; }
-keep class io.ktor.client.engine.okhttp.OkHttpEngineContainer { *; }
-keep class * implements io.ktor.client.HttpClientEngineContainer { *; }

-keep class io.ktor.serialization.kotlinx.KotlinxSerializationExtensionProvider { *; }
-keep class io.ktor.serialization.kotlinx.json.KotlinxSerializationJsonExtensionProvider { *; }
-keep class * implements io.ktor.serialization.kotlinx.KotlinxSerializationExtensionProvider { *; }

-keep class coil3.util.FetcherServiceLoaderTarget { *; }
-keep class coil3.network.okhttp.internal.OkHttpNetworkFetcherServiceLoaderTarget { *; }
-keep class * implements coil3.util.FetcherServiceLoaderTarget { *; }

-keep class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keep class kotlinx.coroutines.swing.SwingDispatcherFactory { *; }
-keep class * implements kotlinx.coroutines.internal.MainDispatcherFactory { *; }

-keep class org.freedesktop.dbus.spi.transport.ITransportProvider { *; }
-keep class org.freedesktop.dbus.transport.jre.NativeTransportProvider { *; }
-keep class * implements org.freedesktop.dbus.spi.transport.ITransportProvider { *; }

-keep class kotlin.reflect.jvm.internal.impl.builtins.BuiltInsLoader { *; }
-keep class kotlin.reflect.jvm.internal.impl.km.internal.extensions.MetadataExtensions { *; }
-keep class kotlin.reflect.jvm.internal.impl.resolve.ExternalOverridabilityCondition { *; }

# ── 反射密集但体积小的库（整体保留）─────────────────────────
-keep class kotlin.reflect.** { *; }
-keep class kotlin.jvm.internal.** { *; }
-keep class com.sun.jna.** { *; }
-keep class com.funny.data_saver.** { *; }

# ── 忽略告警（可选依赖 / 平台相关类）────────────────────────
-dontwarn okhttp3.internal.graal.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.shakster.gifkt.**
-dontwarn com.sun.jna.**
-dontwarn org.jetbrains.skiko.**
-dontwarn java.lang.**
-dontwarn javax.**
-dontwarn sun.**
-dontwarn jdk.**
-dontwarn org.graalvm.**
-dontwarn android.**
