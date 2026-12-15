# sherpa-onnx's native code reads config fields and calls methods by name over JNI,
# and the AAR ships no consumer rules.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# ML Kit finds its components by name (manifest metadata) and builds them by reflection
# through their no-argument constructors; R8 full mode would otherwise strip those.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# ONNX Runtime's native code creates Java objects and reads fields by name.
-keep class ai.onnxruntime.** { *; }
