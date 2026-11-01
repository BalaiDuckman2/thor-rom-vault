# Release non minifiée par défaut. Si vous activez R8, gardez les modèles sérialisés :
-keepclassmembers class com.thor.romvault.data.** { *; }
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
