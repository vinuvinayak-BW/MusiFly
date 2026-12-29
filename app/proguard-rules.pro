# Preserve annotation metadata and generic types used by Gson and Retrofit.
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault

# Models explicitly annotated with AndroidX @Keep.
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Room-generated implementations and annotated schema types.
-keep @androidx.room.Database class * { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class **_Impl extends androidx.room.RoomDatabase { *; }

# Gson also reads persisted and wire-format models without @Keep.
-keep class com.example.musifly.data.SmartPlaylistRules { *; }
-keep class com.example.musifly.playback.SavedPlaybackItem { *; }
-keep class com.example.musifly.playback.SavedPlaybackState { *; }
-keep class com.example.musifly.social.JamPlaybackState { *; }
-keep class com.example.musifly.social.JamSnapshot { *; }
-keep class com.example.musifly.social.JamWireMessage { *; }
-keep class com.example.musifly.social.JamCommand { *; }
-keep class com.example.musifly.social.JamTrackSeed { *; }

# Android instantiates the Media3 service from the manifest.
-keep class com.example.musifly.MusicPlaybackService { public <init>(); }

# Retain extractor entry points and implementations used by NewPipe.
-keep class org.schabi.newpipe.extractor.** { *; }

# Optional desktop-only Rhino APIs absent from Android, as reported by R8.
-dontwarn java.beans.BeanDescriptor
-dontwarn java.beans.BeanInfo
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor
-dontwarn javax.script.AbstractScriptEngine
-dontwarn javax.script.Bindings
-dontwarn javax.script.Compilable
-dontwarn javax.script.CompiledScript
-dontwarn javax.script.Invocable
-dontwarn javax.script.ScriptContext
-dontwarn javax.script.ScriptEngine
-dontwarn javax.script.ScriptEngineFactory
-dontwarn javax.script.ScriptException
-dontwarn javax.script.SimpleBindings
-dontwarn jdk.dynalink.CallSiteDescriptor
-dontwarn jdk.dynalink.DynamicLinker
-dontwarn jdk.dynalink.DynamicLinkerFactory
-dontwarn jdk.dynalink.NamedOperation
-dontwarn jdk.dynalink.Namespace
-dontwarn jdk.dynalink.NamespaceOperation
-dontwarn jdk.dynalink.Operation
-dontwarn jdk.dynalink.RelinkableCallSite
-dontwarn jdk.dynalink.StandardNamespace
-dontwarn jdk.dynalink.StandardOperation
-dontwarn jdk.dynalink.linker.GuardedInvocation
-dontwarn jdk.dynalink.linker.GuardingDynamicLinker
-dontwarn jdk.dynalink.linker.LinkRequest
-dontwarn jdk.dynalink.linker.LinkerServices
-dontwarn jdk.dynalink.linker.TypeBasedGuardingDynamicLinker
-dontwarn jdk.dynalink.linker.support.CompositeTypeBasedGuardingDynamicLinker
-dontwarn jdk.dynalink.linker.support.Guards
-dontwarn jdk.dynalink.support.ChainedCallSite
