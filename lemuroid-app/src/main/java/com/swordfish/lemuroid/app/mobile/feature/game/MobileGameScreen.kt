package com.swordfish.lemuroid.app.mobile.feature.game

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.RectF
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.swordfish.lemuroid.app.shared.game.BaseGameScreenViewModel
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelTouchControls.Companion.MENU_LOADING_ANIMATION_MILLIS
import com.swordfish.lemuroid.app.shared.settings.HapticFeedbackMode
import com.swordfish.touchinput.controller.R
import com.swordfish.touchinput.radial.LemuroidPadTheme
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme
import com.swordfish.touchinput.radial.sensors.TiltConfiguration
import com.swordfish.touchinput.radial.settings.LayoutProfile
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import com.swordfish.touchinput.radial.ui.GlassSurface
import com.swordfish.touchinput.radial.ui.LemuroidButtonForeground
import com.swordfish.touchinput.radial.ui.LemuroidButtonPressFeedback
import com.swordfish.touchinput.radial.ui.LemuroidControlBackground
import com.swordfish.touchinput.radial.ui.LemuroidFlatButtonForeground
import com.swordfish.touchinput.radial.ui.LemuroidShoulderButtonForeground
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import gg.padkit.controls.ControlButton
import gg.padkit.ids.Id
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.Variable
import gg.padkit.inputstate.InputState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Rectangle (in game-view pixels) where the emulated picture is drawn.
 *
 * The picture always keeps the aspect ratio reported by the core. Its width is
 * a fraction ([scale]) of the screen width, so shrinking it leaves horizontal
 * room to pan the picture with [offsetX]. Vertically it starts at the
 * display-cutout safe area and can be pushed down with [offsetY].
 */
private data class ViewportBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

private fun computeViewportBounds(
    screenW: Float,
    screenH: Float,
    aspect: Float,
    offsetY: Float,
    safeTop: Float,
): ViewportBounds {
    // The picture always spans the full width; only its vertical position can
    // be changed, and it may never be pushed off the bottom of the screen.
    val pictureWidth = screenW
    val pictureHeight = minOf(pictureWidth / aspect, screenH)
    val maxTop = (screenH - pictureHeight).coerceAtLeast(safeTop)
    val top = (safeTop + offsetY).coerceIn(safeTop, maxTop)
    val bottom = (top + pictureHeight).coerceAtMost(screenH)
    return ViewportBounds(0f, top, screenW, bottom)
}

/**
 * The rectangle the picture REALLY occupies.
 *
 * The GL viewport is handed to the core as a rectangle, and the core keeps
 * its own aspect ratio INSIDE that rectangle. In landscape the rectangle is
 * the whole screen, so the core leaves black bars on the left and the right.
 * These bars are where the side keys live, so the real picture rectangle is
 * needed to place them.
 */
private data class PictureBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerY: Float get() = (top + bottom) / 2f
}

private fun visiblePictureBounds(
    bounds: ViewportBounds,
    aspect: Float,
): PictureBounds {
    if (bounds.width <= 0f || bounds.height <= 0f) {
        return PictureBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
    }
    val pictureWidth = minOf(bounds.width, bounds.height * aspect)
    val pictureHeight = minOf(bounds.height, bounds.width / aspect)
    val left = bounds.left + (bounds.width - pictureWidth) / 2f
    val top = bounds.top + (bounds.height - pictureHeight) / 2f
    return PictureBounds(left, top, left + pictureWidth, top + pictureHeight)
}

/**
 * Settings.scale is a normalized 0..1 value lerped between MIN_SCALE (0.75)
 * and MAX_SCALE (1.5). BaseLayout uses it as "primaryDialMaxSize", i.e. an
 * UPPER BOUND: on portrait the pad container caps it around 1.07-1.09x, so
 * anything above this point is a no-op. Expose only the effective range so
 * the whole slider travel does something.
 * 1.09x -> (1.09 - 0.75) / (1.5 - 0.75) = 0.4533
 */
private const val MAX_EFFECTIVE_SCALE = 0.4533f

/**
 * The picture spans the full screen width, so it can only be pushed down.
 * Beyond this point it would run off the bottom of the screen, so the
 * slider stops here (the real clamp lives in [computeViewportBounds]).
 */
private const val MAX_VIEWPORT_OFFSET_Y_DP = 200f

/**
 * How far the flat key cap row may leave the bottom edge of the game
 * picture. A negative value pulls it back over the picture.
 */
private const val MIN_KEY_ROW_GAP_DP = -40f
private const val MAX_KEY_ROW_GAP_DP = 160f

/**
 * Extra vertical offset (dp) of the flat key cap row, on top of the
 * configurable gap between the picture and the row.
 *
 * The GBA portrait set floats its row 80 dp higher, so the four keys sit
 * right below the game picture instead of in the middle of the screen.
 */
private fun keyRowExtraOffsetDp(profile: LayoutProfile): Float =
    when (profile) {
        LayoutProfile.GBA_PORTRAIT -> -80f
        else -> 0f
    }

/**
 * Which of the operation blocks the layout editor is currently showing.
 * Only one is visible at a time so the panel never covers the pads.
 */
private const val SECTION_PICTURE = 0
private const val SECTION_LEFT = 1
private const val SECTION_RIGHT = 2
private const val SECTION_KEYS = 3

/**
 * Geometry of one flat key cap row.
 *
 * @param capHeight height of the visible key cap
 * @param touchHeight height of the (mostly invisible) touch target
 * @param sideKeyWidth width of the L / R shoulder keys, 0 when the console
 *   has no shoulder buttons
 * @param midKeyWidth width of SELECT / START
 * @param rowWidth total width of the row
 */
private data class KeyRowSpec(
    val capHeight: Dp,
    val touchHeight: Dp,
    val rowGap: Dp,
    val sideKeyWidth: Dp,
    val midKeyWidth: Dp,
    val rowWidth: Dp,
    val hasShoulderKeys: Boolean,
)

/**
 * Key cap geometry of one layout profile, portrait orientation.
 *
 * The NDS row is very flat: it sits right under the picture, which leaves
 * almost no room. The other consoles have space, so their SELECT / START
 * caps are much taller.
 */
private fun keyRowSpec(
    profile: LayoutProfile,
    screenWidthDp: Dp,
): KeyRowSpec {
    return when (profile) {
        LayoutProfile.NDS -> {
            val margin = 20.dp
            val gap = 20.dp
            val side = 58.dp
            val width = screenWidthDp - margin * 2
            KeyRowSpec(
                capHeight = 15.dp,
                touchHeight = 30.dp,
                rowGap = gap,
                sideKeyWidth = side,
                midKeyWidth = (width - side * 2 - gap * 3) / 2,
                rowWidth = width,
                hasShoulderKeys = true,
            )
        }

        LayoutProfile.GBC -> {
            val margin = 24.dp
            val gap = 24.dp
            val width = screenWidthDp - margin * 2
            KeyRowSpec(
                capHeight = 26.dp,
                touchHeight = 46.dp,
                rowGap = gap,
                sideKeyWidth = 0.dp,
                midKeyWidth = (width - gap) / 2,
                rowWidth = width,
                hasShoulderKeys = false,
            )
        }

        else -> {
            val margin = 20.dp
            val gap = 16.dp
            val side = 74.dp
            val width = screenWidthDp - margin * 2
            KeyRowSpec(
                capHeight = 26.dp,
                touchHeight = 46.dp,
                rowGap = gap,
                sideKeyWidth = side,
                midKeyWidth = (width - side * 2 - gap * 3) / 2,
                rowWidth = width,
                hasShoulderKeys = true,
            )
        }
    }
}

/**
 * The four keys of the landscape layout.
 */
private enum class LandscapeKey(val label: String) {
    L("L"),
    SELECT("SELECT"),
    R("R"),
    START("START"),
}

/**
 * Replace the position of one of the four landscape keys.
 */
private fun TouchControllerSettingsManager.LandscapeKeyLayout.withPosition(
    key: LandscapeKey,
    transform: (TouchControllerSettingsManager.LandscapeKeyPosition) -> TouchControllerSettingsManager.LandscapeKeyPosition,
): TouchControllerSettingsManager.LandscapeKeyLayout {
    return when (key) {
        LandscapeKey.L -> copy(l = transform(l))
        LandscapeKey.SELECT -> copy(select = transform(select))
        LandscapeKey.R -> copy(r = transform(r))
        LandscapeKey.START -> copy(start = transform(start))
    }
}

/**
 * Size of one key in the landscape side layout.
 */
private const val LANDSCAPE_KEY_WIDTH_DP = 62f
private const val LANDSCAPE_KEY_HEIGHT_DP = 30f

/**
 * How far a side key may be moved away from the picture. The limit keeps
 * the keys inside the black bars of the screen.
 */
private const val MAX_LANDSCAPE_KEY_OFFSET_X_DP = 120f

/**
 * Vertical range of a side key. It is generous on purpose, the real limit
 * is the screen itself - the key is clamped so it never leaves it.
 */
private const val MAX_LANDSCAPE_KEY_OFFSET_Y_DP = 400f

/**
 * Custom build: the core options that decide how the two DS screens are put
 * together. melonDS writes the values with dashes, DeSmuME with slashes.
 */
private const val MELONDS_SCREEN_LAYOUT_KEY = "melonds_screen_layout1"
private const val MELONDS_SCREEN_LAYOUT_COUNT_KEY = "melonds_number_of_screen_layouts"
private const val MELONDS_SCREEN_LAYOUT_STACKED = "top-bottom"
private const val MELONDS_SCREEN_LAYOUT_SIDE_BY_SIDE = "left-right"
private const val DESMUME_SCREEN_LAYOUT_KEY = "desmume_screens_layout"
private const val DESMUME_SCREEN_LAYOUT_STACKED = "top/bottom"
private const val DESMUME_SCREEN_LAYOUT_SIDE_BY_SIDE = "left/right"

/**
 * Custom build: pushes the stacked DS screen layout to the core.
 *
 * LibretroDroid only tells the core that an option changed when the value
 * really changed. A layout that is already stored in the option map but not
 * applied by the core (which happens after a core re-creation) would be
 * ignored, so a different value is written first to make the core react.
 */
private fun pushStackedLayout(
    gameView: GLRetroView,
    variable: Variable,
    stackedValue: String,
    sideBySideValue: String,
) {
    if (variable.value == stackedValue) {
        gameView.updateVariables(
            Variable(variable.key, sideBySideValue, variable.description),
        )
    }

    gameView.updateVariables(
        Variable(variable.key, stackedValue, variable.description),
    )
}

private fun formatScale(value: Float): String =
    String.format(
        Locale.US,
        "%.2f×",
        TouchControllerSettingsManager.MIN_SCALE +
            (TouchControllerSettingsManager.MAX_SCALE - TouchControllerSettingsManager.MIN_SCALE) * value,
    )

@Composable
fun MobileGameScreen(viewModel: BaseGameScreenViewModel) {
    // Rotation policy, per console:
    //   GBA          -> follows the device in both directions; its portrait and landscape
    //                   key layouts are both adapted;
    //   GB / GBC     -> portrait only, there is no adapted landscape layout;
    //   NDS          -> portrait only, the dual-screen layout is stacked vertically.
    // FULL_SENSOR behaves like "auto-rotate on" for this screen alone: it follows the
    // device even when the system auto-rotate switch is off, and because it is an
    // activity-scoped request, leaving the game restores the launcher untouched.
    val hostActivity = LocalContext.current.findActivity()
    LaunchedEffect(viewModel.systemId) {
        hostActivity?.requestedOrientation =
            when (viewModel.systemId) {
                SystemID.GBA.dbname -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                SystemID.GB.dbname, SystemID.GBC.dbname, SystemID.NDS.dbname ->
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = constraints.maxWidth > constraints.maxHeight
        val density = LocalDensity.current
        val screenWidthDp = with(density) { constraints.maxWidth.toDp() }
        val screenHeightDp = with(density) { constraints.maxHeight.toDp() }
        val safeTopPx = WindowInsets.displayCutout.getTop(density).toFloat()
        // WindowInsets.displayCutout is a @Composable getter, so it has to be
        // read once here and then reused.
        val cutoutInsets = WindowInsets.displayCutout

        val orientation =
            if (isLandscape) {
                TouchControllerSettingsManager.Orientation.LANDSCAPE
            } else {
                TouchControllerSettingsManager.Orientation.PORTRAIT
            }

        LaunchedEffect(isLandscape) {
            viewModel.onScreenOrientationChanged(orientation)
        }

        val controllerConfigState = viewModel.getTouchControllerConfig().collectAsState(null)
        val touchControlsVisibleState = viewModel.isTouchControllerVisible().collectAsState(false)
        val touchControllerSettingsState =
            viewModel
                .getTouchControlsSettings(density, cutoutInsets)
                .collectAsState(null)

        val touchControllerSettings = touchControllerSettingsState.value
        val currentControllerConfig = controllerConfigState.value
        val controllerId = currentControllerConfig?.touchControllerID

        // The four completely independent control sets. The one that belongs
        // to the console running right now decides what is drawn on screen.
        val layoutProfile = controllerId?.let { LayoutProfile.of(it, orientation) }

        val tiltConfiguration = viewModel.getTiltConfiguration().collectAsState(TiltConfiguration.Disabled)
        val tiltSimulatedStates = viewModel.getSimulatedTiltEvents().collectAsState(InputState())
        val tiltSimulatedControls = remember { derivedStateOf { tiltConfiguration.value.controlIds() } }

        val touchGamePads = currentControllerConfig?.getTouchControllerConfig()
        val leftGamePad = touchGamePads?.leftComposable
        val rightGamePad = touchGamePads?.rightComposable

        val hapticFeedbackMode =
            viewModel
                .getTouchHapticFeedbackMode()
                .collectAsState(HapticFeedbackMode.NONE)

        val padHapticFeedback =
            when (hapticFeedbackMode.value) {
                HapticFeedbackMode.NONE -> HapticFeedbackType.NONE
                HapticFeedbackMode.PRESS -> HapticFeedbackType.PRESS
                HapticFeedbackMode.PRESS_RELEASE -> HapticFeedbackType.PRESS_RELEASE
            }

        // Custom build: the core reports its aspect ratio (and can change it at
        // runtime). Poll it so the viewport rectangle adapts per game: GBA 3:2,
        // GBC 10:9, NDS 4:3 all get their own height while sharing the same top.
        val currentAspect by produceState(initialValue = 0f) {
            while (true) {
                val measured = runCatching { AspectRatioNative.nativeAspectRatio() }.getOrDefault(0f)
                if (measured > 0.1f) value = measured
                delay(1000L)
            }
        }

        // Custom build: the two DS screens have to be STACKED (top / bottom).
        // Some core layouts put them side by side, and then the picture becomes
        // a wide band instead of the tall column the NDS portrait set expects.
        //
        // The layout is a core option and core options do not survive a core
        // re-creation: LibretroDroid re-creates the core every time the GL
        // surface comes back (game menu, recents screen, ...), and the fresh
        // core starts over with its own default, which puts the screens side
        // by side. The option therefore has to be pushed again after every
        // such event, so the loop below watches the aspect ratio the core
        // reports and restores the stacked layout as long as the screens are
        // not stacked.
        LaunchedEffect(layoutProfile) {
            if (layoutProfile != LayoutProfile.NDS) return@LaunchedEffect

            var lastPushAt = 0L
            while (isActive) {
                delay(300L)

                // Each iteration is isolated: a transient failure while the
                // core is being re-created must not kill the whole guard. The
                // view instance is re-read every time because the GL view is
                // re-created when the surface comes back (game menu, recents).
                try {
                    // Stacked DS screens are always taller than wide (2:3),
                    // side by side screens are always wider than tall (8:3).
                    val aspect =
                        runCatching { AspectRatioNative.nativeAspectRatio() }.getOrDefault(0f)

                    if (aspect > 0.1f && aspect <= 1f) continue

                    val now = System.currentTimeMillis()
                    if (now - lastPushAt < 1000L) continue
                    lastPushAt = now

                    val gameView = viewModel.retroGameView.retroGameViewFlow()

                    val variables = gameView.getVariables()

                    val melonDsLayout =
                        variables.firstOrNull { variable -> variable.key == MELONDS_SCREEN_LAYOUT_KEY }
                    val desmumeLayout =
                        variables.firstOrNull { variable -> variable.key == DESMUME_SCREEN_LAYOUT_KEY }

                    when {
                        melonDsLayout != null ->
                            pushStackedLayout(
                                gameView,
                                melonDsLayout,
                                MELONDS_SCREEN_LAYOUT_STACKED,
                                MELONDS_SCREEN_LAYOUT_SIDE_BY_SIDE,
                            )

                        desmumeLayout != null ->
                            pushStackedLayout(
                                gameView,
                                desmumeLayout,
                                DESMUME_SCREEN_LAYOUT_STACKED,
                                DESMUME_SCREEN_LAYOUT_SIDE_BY_SIDE,
                            )

                        // The core has not registered its options (yet), so the
                        // key is unknown: push every known one, the core only
                        // reads the key it knows.
                        else ->
                            gameView.updateVariables(
                                Variable(
                                    MELONDS_SCREEN_LAYOUT_KEY,
                                    MELONDS_SCREEN_LAYOUT_STACKED,
                                    "Screen Layout #1",
                                ),
                                Variable(
                                    MELONDS_SCREEN_LAYOUT_COUNT_KEY,
                                    "1",
                                    "# of Screen Layouts",
                                ),
                                Variable(
                                    DESMUME_SCREEN_LAYOUT_KEY,
                                    DESMUME_SCREEN_LAYOUT_STACKED,
                                    "Screen Layout",
                                ),
                            )
                    }

                    android.util.Log.d(
                        "LemuroidVP",
                        "NDS: restoring the stacked screen layout (aspect=$aspect)",
                    )
                } catch (e: Exception) {
                    android.util.Log.w("LemuroidVP", "Could not stack the DS screens (will retry)", e)
                }
            }
        }

        // Custom build: absolute X/Y pad offsets, per-side scale, vertical
        // viewport offset. Pad offsets use Modifier.offset (no measurement
        // change), and the viewport is computed from the screen size alone -
        // never from pad bounds - so dragging/scaling pads cannot move the
        // picture.
        val isEditing = viewModel.isEditControlShown().collectAsState(false).value
        val leftOffsetX = remember { mutableStateOf(0f) }
        val leftOffsetY = remember { mutableStateOf(0f) }
        val rightOffsetX = remember { mutableStateOf(0f) }
        val rightOffsetY = remember { mutableStateOf(0f) }
        val leftScale = remember { mutableStateOf(TouchControllerSettingsManager.DEFAULT_SCALE) }
        val rightScale = remember { mutableStateOf(TouchControllerSettingsManager.DEFAULT_SCALE) }
        val viewportOffsetY = remember { mutableStateOf(0f) }
        val menuOffsetY = remember { mutableStateOf(0f) }
        val keyRowGap = remember { mutableStateOf(0f) }
        val menuCorner = remember { mutableStateOf(TouchControllerSettingsManager.MenuCorner.TOP_RIGHT) }
        // Position of the four keys in the landscape side layout.
        val landscapeKeys =
            remember {
                mutableStateOf(TouchControllerSettingsManager.LandscapeKeyLayout())
            }
        // Which of the four landscape keys the editor is adjusting.
        var selectedLandscapeKey by remember { mutableStateOf(LandscapeKey.L) }
        // Which operation block the editor shows right now (picture / left /
        // right / keys). Only one is visible at a time so the panel stays compact.
        var selectedSection by remember { mutableStateOf(SECTION_PICTURE) }

        // ---- Layout profile selection ----------------------------------
        // The editor always works on ONE of the four sets. While nothing is
        // picked explicitly it follows the console that is running, so the
        // panel opens on the set the user is actually looking at.
        var editingProfileOverride by remember { mutableStateOf<LayoutProfile?>(null) }
        val editingProfile = editingProfileOverride ?: layoutProfile ?: LayoutProfile.NDS

        // After a rotation the running console can be a different one (the
        // GBA portrait set becomes the GBA landscape set), so the editor
        // follows the console again.
        LaunchedEffect(isLandscape) {
            editingProfileOverride = null
        }

        var editingSettings by
            remember { mutableStateOf<TouchControllerSettingsManager.Settings?>(null) }

        LaunchedEffect(editingProfile) {
            viewModel
                .getLayoutProfileSettings(editingProfile, density, cutoutInsets)
                .collect { editingSettings = it }
        }

        // While the editor works on the set that is running, its values are
        // applied live. When another set is edited, the screen keeps the
        // values of the running one.
        val editingRunningProfile = isEditing && editingProfile == layoutProfile

        LaunchedEffect(editingSettings) {
            editingSettings?.let { settings ->
                leftOffsetX.value = settings.offsetX
                leftOffsetY.value = settings.offsetY
                rightOffsetX.value = settings.offsetXForRight()
                rightOffsetY.value = settings.offsetYForRight()
                // Legacy values (up to 1.0 / 1.50x) are clamped to the effective
                // range; visually they were already identical to the cap.
                leftScale.value = settings.scale.coerceIn(0f, MAX_EFFECTIVE_SCALE)
                rightScale.value = settings.scaleForRight().coerceIn(0f, MAX_EFFECTIVE_SCALE)
                viewportOffsetY.value = settings.viewportOffsetY
                menuOffsetY.value = settings.menuOffsetY
                keyRowGap.value = settings.keyRowGap ?: editingProfile.defaultKeyRowGap
                menuCorner.value = settings.menuCorner
                landscapeKeys.value = settings.landscapeKeys
            }
        }

        // Values that are actually used on screen.
        val appliedViewportOffsetY =
            if (editingRunningProfile) {
                viewportOffsetY.value
            } else {
                touchControllerSettings?.viewportOffsetY ?: 0f
            }
        val appliedMenuOffsetY =
            if (editingRunningProfile) {
                menuOffsetY.value
            } else {
                touchControllerSettings?.menuOffsetY ?: 0f
            }
        val appliedKeyRowGap =
            if (editingRunningProfile) {
                keyRowGap.value
            } else {
                touchControllerSettings?.keyRowGap
                    ?: layoutProfile?.defaultKeyRowGap
                    ?: 0f
            }
        val appliedMenuCorner =
            if (editingRunningProfile) {
                menuCorner.value
            } else {
                touchControllerSettings?.menuCorner
                    ?: TouchControllerSettingsManager.MenuCorner.TOP_RIGHT
            }
        val appliedLandscapeKeys =
            if (editingRunningProfile) {
                landscapeKeys.value
            } else {
                touchControllerSettings?.landscapeKeys
                    ?: TouchControllerSettingsManager.LandscapeKeyLayout()
            }

        PadKit(
            modifier = Modifier.fillMaxSize(),
            onInputEvents = { viewModel.handleVirtualInputEvent(it) },
            hapticFeedbackType = padHapticFeedback,
            simulatedState = tiltSimulatedStates,
            simulatedControlIds = tiltSimulatedControls,
        ) {
            val localContext = LocalContext.current
            val lifecycle = LocalLifecycleOwner.current
            val fullScreenPosition = remember { mutableStateOf<Rect?>(null) }

            AndroidView(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { fullScreenPosition.value = it.boundsInRoot() },
                factory = {
                    viewModel.createRetroView(localContext, lifecycle)
                },
            )

            val fullPos = fullScreenPosition.value

            // The emulated picture is drawn in this rectangle (game-view
            // pixels). It keeps the aspect ratio reported by the core and can
            // be pushed down with the vertical offset. Both the GL viewport
            // and the flat key row use the same numbers, so the key row always
            // follows the picture when it is moved.
            val viewportBounds =
                remember(
                    fullPos,
                    currentAspect,
                    appliedViewportOffsetY,
                    safeTopPx,
                    density,
                ) {
                    val full = fullPos ?: return@remember null
                    if (full.width <= 0f || full.height <= 0f) return@remember null
                    computeViewportBounds(
                        screenW = full.width,
                        screenH = full.height,
                        aspect = if (currentAspect > 0.1f) currentAspect else 4f / 3f,
                        offsetY = appliedViewportOffsetY * density.density,
                        safeTop = (safeTopPx - full.top).coerceAtLeast(0f),
                    )
                }

            LaunchedEffect(viewportBounds, fullPos) {
                val gameView = viewModel.retroGameView.retroGameViewFlow()
                val bounds = viewportBounds ?: return@LaunchedEffect
                val full = fullPos ?: return@LaunchedEffect
                if (full.width <= 0f || full.height <= 0f) return@LaunchedEffect
                // Native semantics (VideoLayout::updateViewportSize):
                // the Rect is (x, y, width, height) where x/y are the LEFT /
                // TOP edge of the target rectangle and width/height are its
                // SIZE - all normalized to 0..1 of the GL surface. The core
                // keeps its own aspect ratio inside that rectangle, so the
                // rectangle must use the core aspect ratio as well.
                // RectF stores (left, top, right, bottom) and the native side
                // reads right-left / bottom-top as width / height, so the
                // corners are converted to normalized edges here.
                val vpLeft = bounds.left / full.width
                val vpTop = bounds.top / full.height
                val vpWidth = bounds.width / full.width
                val vpHeight = bounds.height / full.height
                val viewport =
                    RectF(
                        vpLeft,
                        vpTop,
                        vpLeft + vpWidth,
                        vpTop + vpHeight,
                    )
                gameView.viewport = viewport
                android.util.Log.d(
                    "LemuroidVP",
                    "full=${full.left},${full.top},${full.right},${full.bottom} " +
                        "aspect=$currentAspect bounds=${bounds.left},${bounds.top}," +
                        "${bounds.right},${bounds.bottom} native=" +
                        "${vpLeft},${vpTop},${vpWidth},${vpHeight}",
                )
            }

            val settings = touchControllerSettings
            val isVisible =
                settings != null &&
                    currentControllerConfig != null &&
                    touchControlsVisibleState.value
            CompositionLocalProvider(LocalLemuroidPadTheme provides LemuroidPadTheme()) {
                ConstraintLayout(
                    modifier = Modifier.fillMaxSize(),
                    constraintSet =
                        GameScreenLayout.buildConstraintSet(
                            isLandscape,
                            currentControllerConfig?.allowTouchOverlay ?: true,
                        ),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .layoutId(GameScreenLayout.CONSTRAINTS_GAME_VIEW)
                                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
                    )

                    if (isVisible && settings != null) {
                        if (!isLandscape) {
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_BOTTOM_CONTAINER),
                            )
                        } else if (!currentControllerConfig.allowTouchOverlay) {
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_LEFT_CONTAINER),
                            )
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_CONTAINER),
                            )
                        }

                        val leftPadSettings =
                            if (editingRunningProfile) {
                                settings.copy(
                                    scale = leftScale.value,
                                    offsetX = leftOffsetX.value,
                                    offsetY = leftOffsetY.value,
                                )
                            } else {
                                settings
                            }
                        val rightPadSettings =
                            if (editingRunningProfile) {
                                settings.rightOnly().copy(
                                    scale = rightScale.value,
                                    offsetX = rightOffsetX.value,
                                    offsetY = rightOffsetY.value,
                                )
                            } else {
                                settings.rightOnly()
                            }

                        leftGamePad?.invoke(
                            this,
                            Modifier.layoutId(GameScreenLayout.CONSTRAINTS_LEFT_PAD),
                            leftPadSettings,
                        )
                        rightGamePad?.invoke(
                            this,
                            Modifier.layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_PAD),
                            rightPadSettings,
                        )

                        GameScreenRunningCentralMenu(
                            modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_GAME_CONTAINER),
                            viewModel = viewModel,
                        )
                    }
                }

                // Custom build: the menu/settings key and the flat key caps
                // (L / SELECT / START / R) no longer belong to the radial
                // clusters. The radial layout forces every secondary slot to
                // be a square, so flat, wide keycaps are impossible in there.
                // They are drawn here instead, on top of the game view.
                if (isVisible && layoutProfile != null) {
                    val overlayBounds = remember { mutableStateOf<Rect?>(null) }

                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { overlayBounds.value = it.boundsInRoot() },
                    ) {
                        // ---- Standalone menu key -----------------------------
                        // Portrait: pinned to the horizontal center.
                        // Landscape: pinned to a corner, because the center
                        // belongs to the key cap row there.
                        val menuAlignment =
                            when {
                                !isLandscape -> Alignment.BottomCenter
                                appliedMenuCorner == TouchControllerSettingsManager.MenuCorner.TOP_RIGHT -> Alignment.TopEnd
                                else -> Alignment.BottomEnd
                            }
                        val menuOffset =
                            when {
                                !isLandscape ->
                                    Modifier.offset(y = (-24f + appliedMenuOffsetY).dp)

                                // Landscape: the key is glued to the corner.
                                // The vertical offset of the portrait layout
                                // is NOT reused here, it would push the key
                                // out of the screen.
                                // Custom build: the key sits 10 dp further to
                                // the right, so it does not overlap the R key.
                                appliedMenuCorner == TouchControllerSettingsManager.MenuCorner.TOP_RIGHT ->
                                    Modifier.offset(x = (-6f).dp, y = 16f.dp)

                                else ->
                                    Modifier.offset(x = (-6f).dp, y = (-16f).dp)
                            }

                        ControlButton(
                            modifier =
                                Modifier
                                    .align(menuAlignment)
                                    .then(menuOffset)
                                    .size(64.dp)
                                    .padding(LocalLemuroidPadTheme.current.padding),
                            id = Id.Key(KeyEvent.KEYCODE_BUTTON_MODE),
                            foreground = { LemuroidButtonForeground(pressed = it, icon = R.drawable.button_menu) },
                            background = { LemuroidControlBackground() },
                        )

                        val overlay = overlayBounds.value

                        if (isLandscape && layoutProfile == LayoutProfile.GBA_LANDSCAPE) {
                            // ---- Landscape GBA: keys on both sides of the picture ---
                            // L and SELECT sit on the left, R and START on the
                            // right. They touch the edge of the picture and
                            // can only be moved away from it, so they never
                            // cover the picture.
                            val bounds = viewportBounds
                            val full = fullPos
                            if (bounds != null && full != null) {
                                // The picture rectangle is computed in game
                                // view coordinates, the keys are placed in
                                // root coordinates.
                                val picture =
                                    remember(bounds, currentAspect, full) {
                                        val local =
                                            visiblePictureBounds(
                                                bounds = bounds,
                                                aspect = if (currentAspect > 0.1f) currentAspect else 4f / 3f,
                                            )
                                        PictureBounds(
                                            left = local.left + full.left,
                                            top = local.top + full.top,
                                            right = local.right + full.left,
                                            bottom = local.bottom + full.top,
                                        )
                                    }

                                // ---- The four keys of the landscape layout -----
                                // L and SELECT sit on the LEFT side of the
                                // picture, R and START on the RIGHT side.
                                // Every key starts right at the edge of the
                                // picture and can only be moved AWAY from it,
                                // so the picture is never covered - not even
                                // while the key is being adjusted. The vertical
                                // displacement is free, but the key is
                                // clamped so that it never leaves the screen.
                                val keyWidthPx = LANDSCAPE_KEY_WIDTH_DP * density.density
                                val keyHeightPx = LANDSCAPE_KEY_HEIGHT_DP * density.density
                                val keyCapHeight = 22.dp
                                val pairGapPx = 10f * density.density
                                val upperBaseYPx = picture.centerY - (keyHeightPx + pairGapPx) / 2f
                                val lowerBaseYPx = picture.centerY + (keyHeightPx + pairGapPx) / 2f
                                val overlayLeftPx = overlay?.left ?: 0f
                                val overlayTopPx = overlay?.top ?: 0f

                                // A key on the left is placed with its RIGHT
                                // edge on the picture edge, a key on the right
                                // with its LEFT edge. All the helpers work in
                                // dp, the picture rectangle is in pixels.
                                fun leftEdgeDp(offsetXDp: Float): Dp {
                                    val leftPx = picture.left - offsetXDp * density.density - keyWidthPx
                                    val clampedPx = if (leftPx < 0f) 0f else leftPx
                                    return ((clampedPx - overlayLeftPx) / density.density).dp
                                }

                                fun rightEdgeDp(offsetXDp: Float): Dp {
                                    val leftPx = picture.right + offsetXDp * density.density
                                    val clampedPx =
                                        if (leftPx + keyWidthPx > full.width) {
                                            full.width - keyWidthPx
                                        } else {
                                            leftPx
                                        }
                                    return ((clampedPx - overlayLeftPx) / density.density).dp
                                }

                                // The vertical offset is free, but the key
                                // must stay on the screen.
                                fun topEdgeDp(centerYPx: Float): Dp {
                                    val half = keyHeightPx / 2f
                                    val center =
                                        centerYPx.coerceIn(
                                            half,
                                            (full.height - half).coerceAtLeast(half),
                                        )
                                    return ((center - half - overlayTopPx) / density.density).dp
                                }

                                val lPosition = appliedLandscapeKeys.l
                                val selectPosition = appliedLandscapeKeys.select
                                val rPosition = appliedLandscapeKeys.r
                                val startPosition = appliedLandscapeKeys.start

                                if (layoutProfile.hasShoulderKeys) {
                                    ControlButton(
                                        modifier =
                                            Modifier
                                                .align(Alignment.TopStart)
                                                .offset(
                                                    x = leftEdgeDp(lPosition.offsetX),
                                                    y = topEdgeDp(upperBaseYPx + lPosition.offsetY * density.density),
                                                )
                                                .size(
                                                    width = LANDSCAPE_KEY_WIDTH_DP.dp,
                                                    height = LANDSCAPE_KEY_HEIGHT_DP.dp,
                                                ),
                                        id = Id.Key(KeyEvent.KEYCODE_BUTTON_L1),
                                        foreground = {
                                            LemuroidShoulderButtonForeground(
                                                pressed = it,
                                                label = "L",
                                                // Custom build: in the GBA landscape
                                                // layout the shoulder caps are the
                                                // other way round, L uses the
                                                // mirrored (right hand) shape.
                                                mirrored = true,
                                                barHeight = keyCapHeight,
                                            )
                                        },
                                        background = { LemuroidControlBackground() },
                                    )
                                }

                                ControlButton(
                                    modifier =
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .offset(
                                                x = leftEdgeDp(selectPosition.offsetX),
                                                y =
                                                    topEdgeDp(
                                                        lowerBaseYPx +
                                                            selectPosition.offsetY * density.density,
                                                    ),
                                            )
                                            .size(
                                                width = LANDSCAPE_KEY_WIDTH_DP.dp,
                                                height = LANDSCAPE_KEY_HEIGHT_DP.dp,
                                            ),
                                    id = Id.Key(KeyEvent.KEYCODE_BUTTON_SELECT),
                                    foreground = {
                                        LemuroidFlatButtonForeground(
                                            pressed = it,
                                            label = "SELECT",
                                            barHeight = keyCapHeight,
                                        )
                                    },
                                    background = { LemuroidControlBackground() },
                                )

                                if (layoutProfile.hasShoulderKeys) {
                                    ControlButton(
                                        modifier =
                                            Modifier
                                                .align(Alignment.TopStart)
                                                .offset(
                                                    x = rightEdgeDp(rPosition.offsetX),
                                                    y = topEdgeDp(upperBaseYPx + rPosition.offsetY * density.density),
                                                )
                                                .size(
                                                    width = LANDSCAPE_KEY_WIDTH_DP.dp,
                                                    height = LANDSCAPE_KEY_HEIGHT_DP.dp,
                                                ),
                                        id = Id.Key(KeyEvent.KEYCODE_BUTTON_R1),
                                        foreground = {
                                            LemuroidShoulderButtonForeground(
                                                pressed = it,
                                                label = "R",
                                                // Custom build: mirrored shape of
                                                // the L cap, see above.
                                                mirrored = false,
                                                barHeight = keyCapHeight,
                                            )
                                        },
                                        background = { LemuroidControlBackground() },
                                    )
                                }

                                ControlButton(
                                    modifier =
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .offset(
                                                x = rightEdgeDp(startPosition.offsetX),
                                                y =
                                                    topEdgeDp(
                                                        lowerBaseYPx +
                                                            startPosition.offsetY * density.density,
                                                    ),
                                            )
                                            .size(
                                                width = LANDSCAPE_KEY_WIDTH_DP.dp,
                                                height = LANDSCAPE_KEY_HEIGHT_DP.dp,
                                            ),
                                    id = Id.Key(KeyEvent.KEYCODE_BUTTON_START),
                                    foreground = {
                                        LemuroidFlatButtonForeground(
                                            pressed = it,
                                            label = "START",
                                            barHeight = keyCapHeight,
                                        )
                                    },
                                    background = { LemuroidControlBackground() },
                                )
                            }
                        } else {
                            // ---- Flat key cap row ------------------------------
                            val spec = keyRowSpec(layoutProfile, screenWidthDp)

                            // Top edge of the key caps, in root pixels.
                            val rowTopYPx =
                                if (overlay == null || fullPos == null) {
                                    null
                                } else if (isLandscape) {
                                    // In landscape the picture covers the whole
                                    // screen, so the row is anchored to the
                                    // bottom of the screen instead.
                                    fullPos.bottom -
                                        with(density) { spec.touchHeight.toPx() } -
                                        12f * density.density
                                } else {
                                    // Portrait: the top edge of the key caps follows
                                    // the bottom edge of the game picture plus the
                                    // configured gap, so the row moves together
                                    // with the picture.
                                    val bounds = viewportBounds
                                    if (bounds == null) {
                                        null
                                    } else {
                                        fullPos.top +
                                            bounds.bottom +
                                            (
                                                appliedKeyRowGap +
                                                    keyRowExtraOffsetDp(layoutProfile)
                                            ) * density.density
                                    }
                                }

                            if (rowTopYPx != null) {
                                val localTopYPx = rowTopYPx - overlay!!.top

                                // Custom build: L is glued to the LEFT edge of the
                                // screen and R to the RIGHT edge, SELECT and START
                                // stay in the middle. The row as a whole still
                                // follows the bottom edge of the game picture.
                                Box(
                                    modifier =
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .offset(y = (localTopYPx / density.density).dp)
                                            .fillMaxWidth()
                                            .height(spec.touchHeight),
                                ) {
                                    if (spec.hasShoulderKeys) {
                                        ControlButton(
                                            modifier =
                                                Modifier
                                                    .align(Alignment.CenterStart)
                                                    .size(
                                                        width = spec.sideKeyWidth,
                                                        height = spec.touchHeight,
                                                    ),
                                            id = Id.Key(KeyEvent.KEYCODE_BUTTON_L1),
                                            foreground = {
                                                LemuroidShoulderButtonForeground(
                                                    pressed = it,
                                                    label = "L",
                                                    mirrored = false,
                                                    barHeight = spec.capHeight,
                                                )
                                            },
                                            background = { LemuroidControlBackground() },
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.align(Alignment.Center),
                                        horizontalArrangement = Arrangement.spacedBy(spec.rowGap),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ControlButton(
                                            modifier =
                                                Modifier.size(
                                                    width = spec.midKeyWidth,
                                                    height = spec.touchHeight,
                                                ),
                                            id = Id.Key(KeyEvent.KEYCODE_BUTTON_SELECT),
                                            foreground = {
                                                LemuroidFlatButtonForeground(
                                                    pressed = it,
                                                    label = "SELECT",
                                                    barHeight = spec.capHeight,
                                                )
                                            },
                                            background = { LemuroidControlBackground() },
                                        )
                                        ControlButton(
                                            modifier =
                                                Modifier.size(
                                                    width = spec.midKeyWidth,
                                                    height = spec.touchHeight,
                                                ),
                                            id = Id.Key(KeyEvent.KEYCODE_BUTTON_START),
                                            foreground = {
                                                LemuroidFlatButtonForeground(
                                                    pressed = it,
                                                    label = "START",
                                                    barHeight = spec.capHeight,
                                                )
                                            },
                                            background = { LemuroidControlBackground() },
                                        )
                                    }

                                    if (spec.hasShoulderKeys) {
                                        ControlButton(
                                            modifier =
                                                Modifier
                                                    .align(Alignment.CenterEnd)
                                                    .size(
                                                        width = spec.sideKeyWidth,
                                                        height = spec.touchHeight,
                                                    ),
                                            id = Id.Key(KeyEvent.KEYCODE_BUTTON_R1),
                                            foreground = {
                                                LemuroidShoulderButtonForeground(
                                                    pressed = it,
                                                    label = "R",
                                                    mirrored = true,
                                                    barHeight = spec.capHeight,
                                                )
                                            },
                                            background = { LemuroidControlBackground() },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom build: the touch-control editor. It is split into four
        // independent operation blocks - picture, left cluster, right cluster
        // and key caps. There is no more "drag the thing on screen" layer:
        // every zone is adjusted numerically, so the zones can never fight
        // each other. The picture block only exposes the vertical axis - it
        // always spans the full width of the screen.
        val editing = editingSettings
        if (isEditing && editing != null) {
            fun saveSettings() {
                val base = editingSettings ?: return
                viewModel.updateLayoutProfileSettings(
                    editingProfile,
                    base.copy(
                        scale = leftScale.value.coerceIn(0f, MAX_EFFECTIVE_SCALE),
                        scaleRight = rightScale.value.coerceIn(0f, MAX_EFFECTIVE_SCALE),
                        offsetX = leftOffsetX.value,
                        offsetY = leftOffsetY.value,
                        offsetXRight = rightOffsetX.value,
                        offsetYRight = rightOffsetY.value,
                        viewportOffsetY = viewportOffsetY.value,
                        menuOffsetY = menuOffsetY.value,
                        keyRowGap = keyRowGap.value,
                        menuCorner = menuCorner.value,
                        landscapeKeys = landscapeKeys.value,
                    ),
                )
            }

            Box(modifier = Modifier.fillMaxSize()) {
                // Dedicated drag handle for the centered menu key. It has its
                // own layer so its touches can never be mistaken for a pad
                // adjustment. X stays locked.
                if (!isLandscape && layoutProfile != null) {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = (-24f + appliedMenuOffsetY).dp)
                                .size(64.dp)
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            menuOffsetY.value =
                                                (menuOffsetY.value + dragAmount.y / density.density)
                                                    .coerceIn(-500f, 24f)
                                        },
                                        onDragEnd = { saveSettings() },
                                    )
                                },
                    )
                }

                // Keep the whole card below the display cutout / punch-hole.
                // Only one operation block is shown at a time (the tabs switch
                // between picture / left cluster / right cluster / keys), so
                // the panel stays short and never hides the pads and the
                // picture the user is trying to align.
                Card(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                            .padding(top = 16.dp, start = 16.dp, end = 16.dp, bottom = 16.dp)
                            .heightIn(max = screenHeightDp * 0.72f),
                    // Custom build: the panel is semi transparent, so the
                    // picture and the keys stay visible while they are being
                    // adjusted.
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        ),
                ) {
                    Column(
                        modifier =
                            Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "按键布局调节",
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                        )

                        // ---- Which of the four independent sets -------------
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LayoutProfile.entries.forEach { profile ->
                                ProfileChip(
                                    label = profile.displayName,
                                    selected = editingProfile == profile,
                                    onClick = { editingProfileOverride = profile },
                                )
                            }
                        }

                        // ---- Tab strip: pick the block to adjust --------------
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SegmentTab(
                                label = "画面",
                                selected = selectedSection == SECTION_PICTURE,
                                onClick = { selectedSection = SECTION_PICTURE },
                            )
                            SegmentTab(
                                label = "左区",
                                selected = selectedSection == SECTION_LEFT,
                                onClick = { selectedSection = SECTION_LEFT },
                            )
                            SegmentTab(
                                label = "右区",
                                selected = selectedSection == SECTION_RIGHT,
                                onClick = { selectedSection = SECTION_RIGHT },
                            )
                            SegmentTab(
                                label = "按键",
                                selected = selectedSection == SECTION_KEYS,
                                onClick = { selectedSection = SECTION_KEYS },
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))

                        // ---- Only the selected block is shown -----------------
                        when (selectedSection) {
                            SECTION_PICTURE -> {
                                Text(text = "画面", fontWeight = FontWeight.Bold)
                                if (isLandscape) {
                                    // In landscape the picture always fills
                                    // the whole height, so the vertical
                                    // slider would do nothing. It is removed
                                    // instead of showing a dead control.
                                    Text(
                                        text = "横屏时画面自动铺满高度，无需调节",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                } else {
                                    AdjustRow(
                                        label = "上下",
                                        value = viewportOffsetY.value,
                                        range = 0f..MAX_VIEWPORT_OFFSET_Y_DP,
                                        steps = 199,
                                        display = "${viewportOffsetY.value.roundToInt()}dp",
                                        onValueChange = { viewportOffsetY.value = it },
                                        onValueChangeFinished = { saveSettings() },
                                    )
                                }
                            }

                            SECTION_LEFT -> {
                                Text(text = "左区", fontWeight = FontWeight.Bold)
                                AdjustRow(
                                    label = "左右",
                                    value = leftOffsetX.value,
                                    range = -120f..120f,
                                    steps = 119,
                                    display = "${leftOffsetX.value.roundToInt()}dp",
                                    onValueChange = { leftOffsetX.value = it },
                                    onValueChangeFinished = { saveSettings() },
                                )
                                AdjustRow(
                                    label = "上下",
                                    value = leftOffsetY.value,
                                    range = -200f..200f,
                                    steps = 199,
                                    display = "${leftOffsetY.value.roundToInt()}dp",
                                    onValueChange = { leftOffsetY.value = it },
                                    onValueChangeFinished = { saveSettings() },
                                )
                                AdjustRow(
                                    label = "大小",
                                    value = leftScale.value,
                                    range = 0f..MAX_EFFECTIVE_SCALE,
                                    steps = 44,
                                    display = formatScale(leftScale.value),
                                    onValueChange = { leftScale.value = it },
                                    onValueChangeFinished = { saveSettings() },
                                )
                            }

                            SECTION_RIGHT -> {
                                Text(text = "右区", fontWeight = FontWeight.Bold)
                                AdjustRow(
                                    label = "左右",
                                    value = rightOffsetX.value,
                                    range = -120f..120f,
                                    steps = 119,
                                    display = "${rightOffsetX.value.roundToInt()}dp",
                                    onValueChange = { rightOffsetX.value = it },
                                    onValueChangeFinished = { saveSettings() },
                                )
                                AdjustRow(
                                    label = "上下",
                                    value = rightOffsetY.value,
                                    range = -200f..200f,
                                    steps = 199,
                                    display = "${rightOffsetY.value.roundToInt()}dp",
                                    onValueChange = { rightOffsetY.value = it },
                                    onValueChangeFinished = { saveSettings() },
                                )
                                AdjustRow(
                                    label = "大小",
                                    value = rightScale.value,
                                    range = 0f..MAX_EFFECTIVE_SCALE,
                                    steps = 44,
                                    display = formatScale(rightScale.value),
                                    onValueChange = { rightScale.value = it },
                                    onValueChangeFinished = { saveSettings() },
                                )
                            }

                            else -> {
                                Text(text = "按键", fontWeight = FontWeight.Bold)

                                // ---- The flat key cap row (portrait only) ------
                                // In landscape the keys live on the sides of
                                // the picture, so there is no row and no gap
                                // to tune. The slider is removed there.
                                if (!isLandscape) {
                                    Text(
                                        text = "画面下边距",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                    AdjustRow(
                                        label = "间距",
                                        value = keyRowGap.value,
                                        range = MIN_KEY_ROW_GAP_DP..MAX_KEY_ROW_GAP_DP,
                                        steps = 199,
                                        display = "${keyRowGap.value.roundToInt()}dp",
                                        onValueChange = { keyRowGap.value = it },
                                        onValueChangeFinished = { saveSettings() },
                                    )
                                }

                                // ---- The menu / settings key --------------------
                                // It only has a corner in landscape, so the
                                // choice is greyed out in portrait.
                                Text(
                                    text = "设置键位置（仅横屏）",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                                Row(
                                    modifier = Modifier.padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ProfileChip(
                                        label = "右上角",
                                        selected =
                                            menuCorner.value ==
                                                TouchControllerSettingsManager.MenuCorner.TOP_RIGHT,
                                        enabled = isLandscape,
                                        onClick = {
                                            menuCorner.value =
                                                TouchControllerSettingsManager.MenuCorner.TOP_RIGHT
                                            saveSettings()
                                        },
                                    )
                                    ProfileChip(
                                        label = "右下角",
                                        selected =
                                            menuCorner.value ==
                                                TouchControllerSettingsManager.MenuCorner.BOTTOM_RIGHT,
                                        enabled = isLandscape,
                                        onClick = {
                                            menuCorner.value =
                                                TouchControllerSettingsManager.MenuCorner.BOTTOM_RIGHT
                                            saveSettings()
                                        },
                                    )
                                }

                                // ---- The landscape side keys -------------------
                                // Only the GBA landscape set uses them, in every
                                // other case the block is greyed out.
                                val landscapeKeysUsable =
                                    isLandscape && editingProfile == LayoutProfile.GBA_LANDSCAPE
                                Text(
                                    text = "横屏键位（仅GBA横屏）",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                                Row(
                                    modifier = Modifier.padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    LandscapeKey.entries.forEach { key ->
                                        ProfileChip(
                                            label = key.label,
                                            selected = selectedLandscapeKey == key,
                                            enabled = landscapeKeysUsable,
                                            onClick = { selectedLandscapeKey = key },
                                        )
                                    }
                                }

                                val selectedPosition =
                                    when (selectedLandscapeKey) {
                                        LandscapeKey.L -> landscapeKeys.value.l
                                        LandscapeKey.SELECT -> landscapeKeys.value.select
                                        LandscapeKey.R -> landscapeKeys.value.r
                                        LandscapeKey.START -> landscapeKeys.value.start
                                    }

                                AdjustRow(
                                    label = "左右",
                                    value = selectedPosition.offsetX,
                                    range = 0f..MAX_LANDSCAPE_KEY_OFFSET_X_DP,
                                    steps = 119,
                                    display = "${selectedPosition.offsetX.roundToInt()}dp",
                                    enabled = landscapeKeysUsable,
                                    onValueChange = { newValue ->
                                        landscapeKeys.value =
                                            landscapeKeys.value.withPosition(
                                                selectedLandscapeKey,
                                            ) { it.copy(offsetX = newValue) }
                                    },
                                    onValueChangeFinished = { saveSettings() },
                                )
                                AdjustRow(
                                    label = "上下",
                                    value = selectedPosition.offsetY,
                                    range = -MAX_LANDSCAPE_KEY_OFFSET_Y_DP..MAX_LANDSCAPE_KEY_OFFSET_Y_DP,
                                    steps = 799,
                                    display = "${selectedPosition.offsetY.roundToInt()}dp",
                                    enabled = landscapeKeysUsable,
                                    onValueChange = { newValue ->
                                        landscapeKeys.value =
                                            landscapeKeys.value.withPosition(
                                                selectedLandscapeKey,
                                            ) { it.copy(offsetY = newValue) }
                                    },
                                    onValueChangeFinished = { saveSettings() },
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { viewModel.resetLayoutProfileSettings(editingProfile) }) {
                                Text(text = stringResource(R.string.touch_customize_button_reset))
                            }
                            TextButton(
                                onClick = {
                                    saveSettings()
                                    viewModel.showEditControls(false)
                                },
                            ) {
                                Text(text = stringResource(R.string.touch_customize_button_done))
                            }
                        }
                    }
                }
            }
        }

        val isLoading =
            viewModel.loadingState
                .collectAsState(true)
                .value

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

/**
 * One tab of the layout editor. Tapping it switches the panel to the
 * matching operation block.
 */
@Composable
private fun RowScope.SegmentTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val background =
        if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        }
    val foreground =
        if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

    Box(
        modifier =
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(background)
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = foreground,
            maxLines = 1,
        )
    }
}

/**
 * One chip of the layout editor: the four layout profiles, the two menu key
 * corners and the four landscape keys.
 *
 * A disabled chip is greyed out and cannot be tapped - the settings that
 * only exist in the landscape layout are shown that way in portrait.
 */
@Composable
private fun RowScope.ProfileChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val background =
        when {
            !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        }
    val foreground =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            selected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }

    Box(
        modifier =
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(background)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = foreground,
            maxLines = 1,
        )
    }
}

/**
 * One adjustable axis of one operation block: a label, a slider with fixed
 * detents and the current value.
 */
@Composable
private fun AdjustRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    display: String,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Extra breathing room above and below every slider row.
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.width(40.dp),
            color =
                if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                },
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { onValueChange(it) },
            onValueChangeFinished = onValueChangeFinished,
            valueRange = range,
            steps = steps,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .height(46.dp),
        )
        Text(
            text = display,
            modifier = Modifier.width(62.dp),
            textAlign = TextAlign.End,
            color =
                if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                },
        )
    }
}

@Composable
private fun PadContainer(modifier: Modifier = Modifier) {
    val theme = LocalLemuroidPadTheme.current
    GlassSurface(
        modifier = modifier,
        cornerRadius = theme.level0CornerRadius,
        fillColor = theme.level0Fill,
        shadowColor = theme.level0Shadow,
        shadowWidth = theme.level0ShadowWidth,
    )
}

@Composable
private fun GameScreenRunningCentralMenu(
    modifier: Modifier = Modifier,
    viewModel: BaseGameScreenViewModel,
) {
    val menuPressed = viewModel.isMenuPressed().collectAsState(false)
    Box(
        modifier = modifier.wrapContentSize(),
        contentAlignment = Alignment.Center,
    ) {
        LemuroidButtonPressFeedback(
            pressed = menuPressed.value,
            animationDurationMillis = MENU_LOADING_ANIMATION_MILLIS,
            icon = R.drawable.button_menu,
        )
    }
}
/** Nearest Activity behind a (possibly wrapped) Compose context. */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
