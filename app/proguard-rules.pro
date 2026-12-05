# LibVLC dipanggil dari kode native (JNI), jangan diubah/dihapus oleh R8.
-keep class org.videolan.libvlc.** { *; }
-dontwarn org.videolan.**
