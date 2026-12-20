package com.swordfish.lemuroid.app.shared.game

import android.app.Activity
import android.content.pm.ActivityInfo
import com.swordfish.lemuroid.lib.library.SystemID

/**
 * Rotation policy for the game screen and for everything shown on top of it.
 *
 * The pause menu and the crash report are separate activities in the same task, so they must
 * ask for the same orientation as the game behind them: otherwise the window manager resolves
 * their (unspecified) orientation from the system setting and the display snaps back to
 * portrait in the middle of a landscape session.
 *
 *   GBA            -> follows the device in both directions (both key layouts are adapted)
 *   GB / GBC       -> portrait only, there is no adapted landscape layout
 *   NDS            -> portrait only, the dual-screen layout is stacked vertically
 *   anything else  -> leave it to the system
 */
object GameScreenOrientation {
    fun requestedFor(systemId: String?): Int =
        when (systemId) {
            SystemID.GBA.dbname -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            SystemID.GB.dbname, SystemID.GBC.dbname, SystemID.NDS.dbname ->
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }

    fun apply(
        activity: Activity?,
        systemId: String?,
    ) {
        val target = requestedFor(systemId)
        if (activity != null && activity.requestedOrientation != target) {
            activity.requestedOrientation = target
        }
    }
}
