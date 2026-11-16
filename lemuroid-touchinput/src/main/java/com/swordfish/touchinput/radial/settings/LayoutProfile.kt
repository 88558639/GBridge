package com.swordfish.touchinput.radial.settings

/**
 * One completely independent set of on-screen controls.
 *
 * The four sets never share a single stored value, so tuning one of them can
 * never move the keys of another one:
 *
 *  - [NDS] - the Nintendo DS (both the MelonDS and the DeSmuME core).
 *  - [GBA_PORTRAIT] - Game Boy Advance, device held upright.
 *  - [GBC] - Game Boy / Game Boy Color.
 *  - [GBA_LANDSCAPE] - Game Boy Advance, device held sideways.
 */
enum class LayoutProfile(
    val key: String,
    /** Short label shown in the layout editor. */
    val displayName: String,
    /**
     * Default gap (dp) between the bottom edge of the game picture and the
     * flat key cap row. The NDS keeps the row glued to the picture, the other
     * sets let it float a little lower.
     */
    val defaultKeyRowGap: Float,
    /**
     * Whether the set shows the L / R shoulder keys. The Game Boy has no
     * shoulder buttons, so the GBC set only shows SELECT and START.
     */
    val hasShoulderKeys: Boolean,
) {
    NDS("NDS", "NDS", 0f, true),
    GBA_PORTRAIT("GBA_0", "GBA竖", 50f, true),
    GBA_LANDSCAPE("GBA_1", "GBA横", 50f, true),
    GBC("GBC", "GBC", 50f, false),
    ;

    companion object {
        fun of(
            controllerID: TouchControllerID,
            orientation: TouchControllerSettingsManager.Orientation,
        ): LayoutProfile? {
            return when (controllerID) {
                TouchControllerID.MELONDS,
                TouchControllerID.DESMUME,
                -> NDS

                TouchControllerID.GB -> GBC

                TouchControllerID.GBA ->
                    if (orientation == TouchControllerSettingsManager.Orientation.LANDSCAPE) {
                        GBA_LANDSCAPE
                    } else {
                        GBA_PORTRAIT
                    }

                else -> null
            }
        }
    }
}
