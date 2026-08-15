# The optional local vendor JAR is reached through reflection so normal builds
# remain possible when the non-redistributable binary is absent.
-keep class waveshare.feng.nfctag.activity.** { *; }
