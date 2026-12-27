# Keep ML Kit, CameraX, Coil, OkHttp, and Compose models safe
-keep class com.example.photoframe.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn okhttp3.**
-dontwarn okio.**
