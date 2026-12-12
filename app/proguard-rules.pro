# Minification is off for the MVP. Add rules here if you enable isMinifyEnabled.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class com.pgrecap.app.**$$serializer { *; }
-keepclassmembers class com.pgrecap.app.** {
    *** Companion;
}
