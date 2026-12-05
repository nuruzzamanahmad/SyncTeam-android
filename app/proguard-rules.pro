# Keep model Firestore & entitas aplikasi dari dikacaukan oleh ProGuard.
-keep class com.edutech.syncteam.model.** { *; }
-keep class com.edutech.syncteam.data.model.** { *; }
-keepclassmembers class com.edutech.syncteam.model.** { *; }
-keepclassmembers class com.edutech.syncteam.data.model.** { *; }
-keepclassmembers class com.edutech.syncteam.data.remote.gemini.** { *; }
# Model User (termasuk field photoBase64) dipetakan oleh refleksi Firestore: nama field jangan diubah.
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod
-keep class com.edutech.syncteam.data.model.User { *; }
