package com.swordfish.touchinput.radial.settings

import android.content.SharedPreferences
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.max
import androidx.core.content.edit
import com.swordfish.lemuroid.common.compose.pxToDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber

class TouchControllerSettingsManager(private val sharedPreferences: SharedPreferences) {
    enum class Orientation {
        PORTRAIT,
        LANDSCAPE,
    }

    /**
     * Corner used by the standalone menu key when the device is in landscape.
     * In portrait the key is always pinned to the horizontal center.
     */
    @Serializable
    enum class MenuCorner {
        TOP_RIGHT,
        BOTTOM_RIGHT,
    }

    /**
     * Position of one key in the landscape side layout.
     *
     * @param offsetX how far the key is moved AWAY from the picture. The
     *   picture edge is the starting point (0) and the key can only move
     *   outwards, so it never covers the picture.
     * @param offsetY vertical displacement. It is free, but the key is
     *   clamped so it never leaves the screen.
     */
    @Serializable
    data class LandscapeKeyPosition(
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
    )

    /**
     * The four keys of the landscape layout. L and SELECT live on the left
     * side of the picture, R and START on the right side.
     */
    @Serializable
    data class LandscapeKeyLayout(
        val l: LandscapeKeyPosition = LandscapeKeyPosition(),
        val select: LandscapeKeyPosition = LandscapeKeyPosition(),
        val r: LandscapeKeyPosition = LandscapeKeyPosition(),
        val start: LandscapeKeyPosition = LandscapeKeyPosition(),
    )

    @Serializable
    data class Settings(
        val scale: Float = DEFAULT_SCALE,
        val rotation: Float = DEFAULT_ROTATION,
        val marginX: Float = DEFAULT_MARGIN_X,
        val marginY: Float = DEFAULT_MARGIN_Y,
        // Legacy split-side fields. Kept so previously saved JSON still decodes.
        // The new editor never writes these; it only writes the absolute offsets.
        val scaleRight: Float? = null,
        val rotationRight: Float? = null,
        val marginXRight: Float? = null,
        val marginYRight: Float? = null,
        // Absolute X/Y displacement in dp, independent for each side.
        // Applied with Modifier.offset (no measurement change -> game viewport fixed).
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
        val offsetXRight: Float? = null,
        val offsetYRight: Float? = null,
        // Vertical position of the game viewport (dp). The top edge is clamped
        // to the display-cutout safe area, so dragging can only move it down.
        val viewportOffsetY: Float = 0f,
        // Kept only so that settings files written by older builds still
        // decode. The editor no longer exposes a picture size - the picture
        // always spans the full screen width.
        val viewportScale: Float = 1f,
        // Same as above: kept for backwards compatibility, no longer used.
        val viewportOffsetX: Float = 0f,
        // Vertical offset (dp, positive = down) of the standalone, horizontally
        // centered menu/settings key used by the NDS layouts. Its X is locked.
        val menuOffsetY: Float = 0f,
        // Gap (dp) between the bottom edge of the game picture and the flat key
        // cap row. Null = use the default of the layout profile (the GBA and
        // GBC profiles keep the row a bit lower than the picture).
        val keyRowGap: Float? = null,
        // Corner the standalone menu key snaps to in landscape.
        val menuCorner: MenuCorner = MenuCorner.TOP_RIGHT,
        // Position of the four keys in the landscape side layout.
        val landscapeKeys: LandscapeKeyLayout = LandscapeKeyLayout(),
    ) {
        fun scaleForRight(): Float = scaleRight ?: scale

        fun rotationForRight(): Float = rotationRight ?: rotation

        fun marginXForRight(): Float = marginXRight ?: marginX

        fun marginYForRight(): Float = marginYRight ?: marginY

        fun offsetXForRight(): Float = offsetXRight ?: offsetX

        fun offsetYForRight(): Float = offsetYRight ?: offsetY

        /** Build a plain Settings object holding the right-hand values only. */
        fun rightOnly(): Settings =
            copy(
                scale = scaleForRight(),
                rotation = rotationForRight(),
                marginX = marginXForRight(),
                marginY = marginYForRight(),
                offsetX = offsetXForRight(),
                offsetY = offsetYForRight(),
                scaleRight = null,
                rotationRight = null,
                marginXRight = null,
                marginYRight = null,
                offsetXRight = null,
                offsetYRight = null,
            )
    }

    private fun computeInsetsPaddings(
        density: Density,
        insets: WindowInsets,
    ): PaddingValues {
        val result =
            PaddingValues(
                insets.getLeft(density, layoutDirection = LayoutDirection.Ltr).pxToDp(density),
                insets.getTop(density).pxToDp(density),
                insets.getRight(density, layoutDirection = LayoutDirection.Ltr).pxToDp(density),
                insets.getBottom(density).pxToDp(density),
            )
        return result
    }

    private val cachedSettings = mutableMapOf<String, MutableStateFlow<Settings?>>()

    /**
     * Settings of the console that is currently running.
     *
     * The three hand-held consoles with a custom key row (NDS, GBA and GBC)
     * are stored per [LayoutProfile], so the four sets never touch each
     * other. Every other console keeps the historic per-controller storage.
     */
    fun observeSettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
        density: Density,
        insets: WindowInsets,
    ): Flow<Settings> {
        val profile = LayoutProfile.of(touchControllerID, orientation)
        return if (profile != null) {
            observeProfileSettings(profile, density, insets)
        } else {
            observeLegacySettings(touchControllerID, orientation, density, insets)
        }
    }

    /**
     * Settings of one of the four independent control sets.
     */
    fun observeProfileSettings(
        profile: LayoutProfile,
        density: Density,
        insets: WindowInsets,
    ): Flow<Settings> {
        val paddings = computeInsetsPaddings(density, insets)
        val horizontalPadding =
            max(
                paddings.calculateLeftPadding(LayoutDirection.Ltr),
                paddings.calculateRightPadding(LayoutDirection.Ltr),
            )
        val verticalPadding = paddings.calculateBottomPadding()
        // Custom build: fall back to the tuned factory JSON for this profile
        // before the bare code defaults, so a fresh install boots with the
        // four layouts exactly as tuned on device.
        val factoryDefault =
            PROFILE_DEFAULTS[profile.key]
                ?.let { runCatching { Json.decodeFromString(Settings.serializer(), it) }.getOrNull() }
        val defaultSettings =
            factoryDefault
                ?: Settings(
                    scale = DEFAULT_SCALE,
                    rotation = DEFAULT_ROTATION,
                    marginX = horizontalPadding.value / MAX_MARGINS,
                    marginY = verticalPadding.value / MAX_MARGINS,
                    keyRowGap = profile.defaultKeyRowGap,
                )
        val settingsKey = getProfilePreferenceString(profile)
        val cachedStateFlow =
            cachedSettings.getOrPut(settingsKey) {
                val currentSettings =
                    sharedPreferences.getString(settingsKey, null)
                        ?.let { Json.decodeFromString(Settings.serializer(), it) }
                        ?: legacySettingsFor(profile)?.let { Json.decodeFromString(Settings.serializer(), it) }
                            ?.also { migrated ->
                                // Copy the old values over so that a reset of
                                // this profile does not resurrect them.
                                sharedPreferences.edit {
                                    putString(settingsKey, Json.encodeToString(Settings.serializer(), migrated))
                                }
                            }

                MutableStateFlow(currentSettings)
            }
        return cachedStateFlow.map { it ?: defaultSettings }
    }

    private fun observeLegacySettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
        density: Density,
        insets: WindowInsets,
    ): Flow<Settings> {
        val paddings = computeInsetsPaddings(density, insets)
        val horizontalPadding =
            max(
                paddings.calculateLeftPadding(LayoutDirection.Ltr),
                paddings.calculateRightPadding(LayoutDirection.Ltr),
            )
        val verticalPadding = paddings.calculateBottomPadding()
        val defaultSettings =
            Settings(
                scale = DEFAULT_SCALE,
                rotation = DEFAULT_ROTATION,
                marginX = horizontalPadding.value / MAX_MARGINS,
                marginY = verticalPadding.value / MAX_MARGINS,
            )
        val settingsKey = getPreferenceString(touchControllerID, orientation)
        val cachedStateFlow =
            cachedSettings.getOrPut(settingsKey) {
                val currentSettings =
                    sharedPreferences.getString(settingsKey, null)
                        ?.let { Json.decodeFromString(Settings.serializer(), it) }

                MutableStateFlow(currentSettings)
            }
        return cachedStateFlow.map { it ?: defaultSettings }
    }

    suspend fun storeSettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
        settings: Settings,
    ) {
        val profile = LayoutProfile.of(touchControllerID, orientation)
        if (profile != null) {
            storeProfileSettings(profile, settings)
        } else {
            storeLegacySettings(touchControllerID, orientation, settings)
        }
    }

    suspend fun storeProfileSettings(
        profile: LayoutProfile,
        settings: Settings,
    ) {
        Timber.d("Updating touch settings for $profile to $settings")
        updateCachedSettings(getProfilePreferenceString(profile), settings)
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                putString(
                    getProfilePreferenceString(profile),
                    Json.encodeToString(Settings.serializer(), settings),
                )
            }
        }
    }

    private suspend fun storeLegacySettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
        settings: Settings,
    ) {
        Timber.d("Updating touch settings for $touchControllerID at $orientation to $settings")
        updateCachedSettings(getPreferenceString(touchControllerID, orientation), settings)
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                putString(
                    getPreferenceString(touchControllerID, orientation),
                    Json.encodeToString(Settings.serializer(), settings),
                )
            }
        }
    }

    private fun updateCachedSettings(
        cacheKey: String,
        settings: Settings?,
    ) {
        val cacheFlow = cachedSettings.getOrPut(cacheKey) { MutableStateFlow(settings) }
        cacheFlow.value = settings
    }

    suspend fun resetSettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
    ) {
        val profile = LayoutProfile.of(touchControllerID, orientation)
        if (profile != null) {
            resetProfileSettings(profile)
        } else {
            resetLegacySettings(touchControllerID, orientation)
        }
    }

    suspend fun resetProfileSettings(profile: LayoutProfile) {
        updateCachedSettings(getProfilePreferenceString(profile), null)
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                remove(getProfilePreferenceString(profile))
                // Custom build: also drop the legacy key. Otherwise legacySettingsFor()
                // resurrects the old layout on reset instead of falling back to the
                // tuned PROFILE_DEFAULTS (which now mirror the current on-device values).
                remove(legacyKeyFor(profile))
            }
        }
    }

    private suspend fun resetLegacySettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
    ) {
        updateCachedSettings(getPreferenceString(touchControllerID, orientation), null)
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                remove(getPreferenceString(touchControllerID, orientation))
            }
        }
    }

    companion object {
        const val DEFAULT_SCALE = 0.5f
        const val DEFAULT_ROTATION = 0.0f
        const val DEFAULT_MARGIN_X = 0.0f
        const val DEFAULT_MARGIN_Y = 0.0f

        const val MAX_ROTATION = 45f
        const val MIN_SCALE = 0.75f
        const val MAX_SCALE = 1.5f

        const val MAX_MARGINS = 96f

        /**
         * Custom build: the tuned control layouts shipped as the factory
         * default. When a profile has never been edited (no value in the
         * preferences and no legacy value to migrate) these JSON blobs are
         * used instead of the bare code defaults, so a fresh install starts
         * with the four sets exactly as they were tuned on device. Editing a
         * set still overrides the value through the preferences as usual.
         */
        private val PROFILE_DEFAULTS: Map<String, String> =
            mapOf(
                "NDS" to
                    """{"scale":0.4533,"scaleRight":0.4533,"offsetX":-7.999996,"offsetY":32.0,"offsetXRight":5.9999924,"offsetYRight":32.0,"menuOffsetY":-115.78524,"keyRowGap":0.0}""",
                "GBC" to
                    """{"scale":0.4533,"marginY":1.0,"scaleRight":0.4533,"offsetXRight":0.0,"offsetYRight":0.0,"keyRowGap":50.0}""",
                "GBA_0" to
                    """{"scale":0.4533,"scaleRight":0.4533,"offsetY":-54.0,"offsetXRight":0.0,"offsetYRight":-52.0,"viewportOffsetY":89.0,"menuOffsetY":-261.5083,"keyRowGap":126.99999}""",
                "GBA_1" to
                    """{"scale":0.17124666,"marginX":0.41964284,"scaleRight":0.27198002,"offsetX":-52.0,"offsetY":-13.999985,"offsetXRight":60.0,"offsetYRight":-20.0,"keyRowGap":50.0,"landscapeKeys":{"l":{"offsetY":-84.0},"select":{"offsetY":-91.0},"r":{"offsetY":-84.0},"start":{"offsetY":-91.0}}}""",
            )
    }

    private fun getPreferenceString(
        controllerID: TouchControllerID,
        orientation: Orientation,
    ): String {
        return "touch_controller_settings_${controllerID}_${orientation.ordinal}"
    }

    private fun getProfilePreferenceString(profile: LayoutProfile): String {
        return "touch_layout_profile_${profile.key}"
    }

    /**
     * Values written by an older build, before the four sets were split.
     * They are copied over once so that no tuning is lost.
     */
    private fun legacyKeyFor(profile: LayoutProfile): String =
        when (profile) {
            LayoutProfile.NDS -> "touch_controller_settings_MELONDS_0"
            LayoutProfile.GBA_PORTRAIT -> "touch_controller_settings_GBA_0"
            LayoutProfile.GBA_LANDSCAPE -> "touch_controller_settings_GBA_1"
            LayoutProfile.GBC -> "touch_controller_settings_GB_0"
        }

    private fun legacySettingsFor(profile: LayoutProfile): String? =
        sharedPreferences.getString(legacyKeyFor(profile), null)
}
