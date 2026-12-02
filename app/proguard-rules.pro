# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class in.ewrpkgp.cdc.data.model.**$$serializer { *; }
-keepclassmembers class in.ewrpkgp.cdc.data.model.** {
    *** Companion;
}

# AppAuth
-keep class net.openid.appauth.** { *; }

# Jsoup
-keeppackagenames org.jsoup.nodes

# Strip debug logs in release
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int i(...);
    public static int d(...);
}
