# ProGuard rules for FamilyPlanner
# This file will be used if minification is enabled in the future.

# Keep Hilt-generated classes
-keep class **Hilt*
-keep class dagger.hilt.** { *; }

# Keep Compose classes
-keep class androidx.compose.** { *; }

# Keep Google API Client classes
-keep class com.google.api.client.** { *; }
-keep class com.google.android.gms.** { *; }

# Keep Kotlin coroutines
-keep class kotlinx.coroutines.** { *; }

# Keep Android system classes
-keep class android.** { *; }
-keep class androidx.** { *; }

# Keep enum values and constructors
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep parcelable implementations
-keep class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}
