# sherpa-onnx's native code reads config fields and calls methods by name over JNI,
# and the AAR ships no consumer rules.
-keep class com.k2fsa.sherpa.onnx.** { *; }
