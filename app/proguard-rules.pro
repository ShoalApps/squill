# Shrinking takes out code nothing uses. Names stay readable, so a crash report still makes sense: the source is public anyway.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# The widget library's background work starts these by name. Its own rules keep the classes but not the way to make one.
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }
-keepclassmembers class * extends androidx.work.InputMerger { <init>(); }
