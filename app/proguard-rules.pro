# WalletQ ProGuard / R8 Rules
# Note: Room, Hilt, and kotlinx.serialization ship their own consumer R8/ProGuard rules.
# Only minimal, targeted project-specific rules are declared below.

# Preserve line numbers for release crash retracing via mapping.txt without exposing local filenames.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve RoomDatabase subclass no-arg constructor for Room's reflective instantiation of *_Impl.
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public <init>();
}

# Preserve nested class metadata and annotations used by kotlinx.serialization @Serializable models.
-keepattributes *Annotation*,InnerClasses
