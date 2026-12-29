# Keep osmdroid classes
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**

# Keep ZXing core
-keep class com.google.zxing.** { *; }

# Keep DriveDeck data models serialized with JSON
-keep class com.yashit.drivedeck.data.** { *; }
