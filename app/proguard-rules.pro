# ProGuard / R8 rules for JiCalc

# Keep source file & line numbers for readable crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room, DataStore, Compose, and Coroutines already bundle consumer ProGuard rules.
# Keep enum values used with valueOf() in PresetPreferencesStore
-keepclassmembers enum com.example.core.engine.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.example.data.local.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
