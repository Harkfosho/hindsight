# ML Kit creates its ComponentRegistrar by reflection. The rule that ships with it (in
# firebase-components 16.1.0) keeps the class but not its constructor, which R8 then removes, and the
# app crashes on launch. The build still passes without this rule; only running the release build fails.
-keepclassmembers class * implements com.google.firebase.components.ComponentRegistrar {
    <init>();
}

# Release builds leave out libandroidx.graphics.path.so (see build.gradle.kts). Before Android 14 the app
# would crash without it once something creates this class. If this check fails, remove it and the exclusion.
-checkdiscard class androidx.graphics.path.PathIteratorPreApi34Impl { <init>(...); }
