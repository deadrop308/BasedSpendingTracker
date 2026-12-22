# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# ---------------------------------------------------------------------------
# CSpend keep rules for R8 (release builds)
# ---------------------------------------------------------------------------

# Firestore turns documents into these classes (toObject) and back (set) by
# reflection: it needs their field names, getters, setters and the no-argument
# constructor. Without this, release builds would read empty groups.
# (AGP 9's strict mode doesn't keep constructors implicitly, so { *; } spells
# out "every member, constructors included".)
-keep class com.vlad.basedspendingtracker.data.household.** { *; }
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# Google Sign-In through Credential Manager loads its Play Services provider by
# reflection (from Android's Credential Manager setup guide)
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** {
  *;
}

# Readable crash reports in Play Console: keep line numbers, hide file names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
