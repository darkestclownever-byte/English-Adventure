# English Adventure — ProGuard/R8 rules
# Keeps public API surface so that reflection-based serialization
# (Gson/Moshi) and Compose navigation still work after minification.

# Keep the Application class and Activities
-keep public class * extends android.app.Application
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider

# Keep @androidx.annotation.Keep annotated classes
-keepnames @androidx.annotation.Keep class *

# Keep model data classes used by Gson serialization
-keepattributes *Annotation*
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class com.ultrahacker.englishadventure.data.model.** { *; }

# Keep Firebase / Firestore generated classes
-keep class com.google.firebase.** { *; }
-keep class com.google.protobuf.** { *; }

# Keep Composable lambdas (Compose runtime needs them)
-keepclassmembers class **$* { *; }

# Keep TTS / Speech Recognition entry points
-keep public class * extends android.speech.tts.TextToSpeech
-keep public class * extends android.speech.RecognizerIntent

# Keep AdMob classes
-keep public class com.google.android.gms.** { *; }
-keep public class com.google.android.ads.** { *; }

# Keep R class references
-keep public class **$R
-keep public class **$R$*
-keep public class **.R

# General safety net: keep everything in the main package
-keep public class com.ultrahacker.englishadventure.** { *; }