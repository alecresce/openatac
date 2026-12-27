# MapLibre
-keep class org.maplibre.android.** { *; }
-dontwarn org.maplibre.android.**

# Keep model classes used by serialization/reflection if added later
-keepattributes *Annotation*
