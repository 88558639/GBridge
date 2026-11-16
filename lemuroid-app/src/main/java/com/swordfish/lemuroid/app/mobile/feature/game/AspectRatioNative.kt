package com.swordfish.lemuroid.app.mobile.feature.game

/**
 * Custom build: reads the libretro core's live aspect ratio from
 * liblibretrodroid.so. The upstream LibretroDroid Java class does not expose it,
 * so we add the corresponding JNI export in the patched native library.
 */
object AspectRatioNative {
    init {
        // Already loaded by LibretroDroid's static block; loading twice is a no-op.
        System.loadLibrary("libretrodroid")
    }

    @JvmStatic
    external fun nativeAspectRatio(): Float
}
