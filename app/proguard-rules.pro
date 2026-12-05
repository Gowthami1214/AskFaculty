# Keep domain models for Firestore deserialization
-keep class com.example.askfaculty.domain.model.** { *; }

# Keep Hilt / Dagger generated classes
-dontwarn dagger.hilt.**

# Keep Firebase Cloud Functions / Firestore / Auth reflection classes
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}

# Strip debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
