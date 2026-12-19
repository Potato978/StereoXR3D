# Keep ONNX Runtime classes
-keep class ai.onnxruntime.** { *; }

# Keep Shizuku classes
-keep class rikka.shizuku.** { *; }

# Keep optional LiteRT classes if loaded dynamically
-keep class com.google.ai.edge.litert.** { *; }
-keep class org.tensorflow.lite.** { *; }
