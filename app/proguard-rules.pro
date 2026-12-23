# Add project specific ProGuard rules here.
# See https://developer.android.com/guide/developing/tools/proguard.html

# Preserve generic signatures, annotations, and line numbers while hiding source filenames.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve @Keep annotated classes and members.
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Preserve Firestore data models used via DocumentSnapshot.toObject() / toObjects().
-keep class com.example.data.UserProfile { *; }
-keep class com.example.data.SocialLink { *; }
-keep class com.example.data.VisitEvent { *; }
-keep class com.example.data.CompetitorInsight { *; }
-keep class com.example.data.ContentSuggestion { *; }
-keep class com.example.data.ScheduledPost { *; }
-keep class com.example.data.AutomationConfig { *; }
-keep class com.example.data.SubscriptionStatus { *; }
-keep class com.example.data.SubscriptionRequest { *; }
-keep class com.example.data.FreeEmailEntry { *; }

# Keep any class using Firestore serialization annotations.
-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId *;
    @com.google.firebase.firestore.ServerTimestamp *;
    @com.google.firebase.firestore.PropertyName *;
    @com.google.firebase.firestore.Exclude *;
}

# Preserve enums used in Firestore error handling and serialization.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve Credential Manager & Google Sign-In / Google ID Token classes.
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn com.google.android.gms.auth.**

# Preserve Firebase App Check reCAPTCHA provider for release builds.
-keep class com.google.firebase.appcheck.recaptcha.** { *; }
-dontwarn com.google.android.recaptcha.**

# Suppress benign warnings from optional transitive references.
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
