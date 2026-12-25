# Only takes unused library code out. Names stay, so that crash reports can be read, and
# nothing is rewritten.
-dontobfuscate
-dontoptimize

# The app's own code, and what native code calls by name.
-keep class io.github.prayasj.portkraken.** { *; }
-keep class io.github.kalasyan.recompa.sdk.** { *; }
-keep class app.amphora.** { *; }
-keep class com.winlator.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

# Found by name while running: Steam's messages, the zstd library's fields, cryptography.
-keep class in.dragonbra.javasteam.** { *; }
-keep class com.google.protobuf.** { *; }
-keep class com.github.luben.zstd.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class io.ktor.client.engine.** implements io.ktor.client.HttpClientEngineContainer { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,SourceFile,LineNumberTable

# For desktop Java only.
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
