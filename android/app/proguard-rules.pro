# Keep Vosk and JNA native bindings intact
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    public *;
}
-dontwarn java.awt.**
