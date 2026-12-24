# FilmSim Studio ProGuard / R8 rules for Release APK & AAB

# Keep CameraX & Camera2Interop classes
-keep class androidx.camera.camera2.** { *; }
-keep class androidx.camera.core.** { *; }
-keep class androidx.camera.lifecycle.** { *; }

# Keep DataStore Preferences
-keep class androidx.datastore.preferences.** { *; }

# Keep ExifInterface tags
-keep class androidx.exifinterface.media.ExifInterface { *; }

# Keep app data models for JSON serialization / LUT metadata
-keep class com.filmsim.studio.app.data.** { *; }
-keep class com.filmsim.studio.app.gl.** { *; }
