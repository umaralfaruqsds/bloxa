# Classes and members looked up by name from JNI (android/jni/bloxa_jni.cpp) must survive minification.
-keep class com.bloxa.android.NativeBridge { native <methods>; }
-keep class com.bloxa.android.platform.PlatformHttp { public static *** send(...); }
-keep class com.bloxa.android.platform.PlatformHttp$HttpResult { *; }
-keep class com.bloxa.android.platform.SecureStore { public static *** load(); public static *** save(...); public static *** clear(); }
