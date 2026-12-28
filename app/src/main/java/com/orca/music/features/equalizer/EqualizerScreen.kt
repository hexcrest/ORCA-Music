package com.orca.music.features.equalizer

import com.orca.music.theme.orca
import com.orca.music.theme.OrcaChrome

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orca.music.core.audio.AudioRouting
import com.orca.music.core.audio.dsp.*
import com.orca.music.core.audio.rust.RustFilterType
import com.orca.music.core.audio.rust.RustPeqBand
import com.orca.music.core.audio.rust.RustPeqPreset
import com.orca.music.core.components.pressableScale
import com.orca.music.core.components.tapHapticClickable
import com.orca.music.core.data.local.UserPreferencesManager
import com.orca.music.core.utils.animatedStatusBarsPadding
import com.orca.music.core.utils.landscapeSafeHorizontalPadding
import kotlin.math.ln
import kotlin.math.round
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(
    onNavigateBack: () -> Unit,
    dspManager: OrcaDspManager,
    userPreferencesManager: UserPreferencesManager? = null,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    val bitPerfectMode by (userPreferencesManager?.bitPerfectModeFlow ?: remember {
        kotlinx.coroutines.flow.MutableStateFlow(false)
    }).collectAsStateWithLifecycle()

    val masterEnabled by dspManager.masterEnabled.collectAsStateWithLifecycle()
    val isAttached by dspManager.isAttached.collectAsStateWithLifecycle()
    val attachError by dspManager.attachError.collectAsStateWithLifecycle()
    val routeContext by dspManager.routeContext.collectAsStateWithLifecycle()

    val bandGains by dspManager.bandGains.collectAsStateWithLifecycle()
    val netPreEqCurveDb by dspManager.netPreEqCurveDb.collectAsStateWithLifecycle()
    val selectedPresetName by dspManager.selectedPresetName.collectAsStateWithLifecycle()
    val savedPresets by dspManager.savedPresets.collectAsStateWithLifecycle()

    val autoDeviceProfile by dspManager.autoDeviceProfile.collectAsStateWithLifecycle()
    val deviceType by dspManager.deviceType.collectAsStateWithLifecycle()
    val effectiveDeviceType by dspManager.effectiveDeviceType.collectAsStateWithLifecycle()
    val deviceQualityTier by dspManager.deviceQualityTier.collectAsStateWithLifecycle()
    val crossfeedEnabled by dspManager.crossfeedEnabled.collectAsStateWithLifecycle()
    val crossfeedStrength by dspManager.crossfeedStrength.collectAsStateWithLifecycle()
    val sbcModeEnabled by dspManager.sbcModeEnabled.collectAsStateWithLifecycle()

    val analogBassEnabled by dspManager.analogBassEnabled.collectAsStateWithLifecycle()
    val analogBassDrive by dspManager.analogBassDrive.collectAsStateWithLifecycle()
    val analogBassWarmth by dspManager.analogBassWarmth.collectAsStateWithLifecycle()
    val analogBassDrift by dspManager.analogBassDrift.collectAsStateWithLifecycle()
    val analogBassPultecBoost by dspManager.analogBassPultecBoost.collectAsStateWithLifecycle()
    val analogBassPultecCut by dspManager.analogBassPultecCut.collectAsStateWithLifecycle()
    val analogBassPultecFreqIndex by dspManager.analogBassPultecFreqIndex.collectAsStateWithLifecycle()

    val dbfbMode by dspManager.dbfbMode.collectAsStateWithLifecycle()
    val hiResEnabled by dspManager.hiResEnabled.collectAsStateWithLifecycle()
    val hdrDynamicsEnabled by dspManager.hdrDynamicsEnabled.collectAsStateWithLifecycle()
    val hdrMode by dspManager.hdrMode.collectAsStateWithLifecycle()
    val surroundMode by dspManager.surroundMode.collectAsStateWithLifecycle()
    val tubeWarmthEnabled by dspManager.tubeWarmthEnabled.collectAsStateWithLifecycle()
    val tubeWarmthIntensity by dspManager.tubeWarmthIntensity.collectAsStateWithLifecycle()
    val mobileBassEnabled by dspManager.mobileBassEnabled.collectAsStateWithLifecycle()
    val mobileBassIntensity by dspManager.mobileBassIntensity.collectAsStateWithLifecycle()
    val harmonicExciterEnabled by dspManager.harmonicExciterEnabled.collectAsStateWithLifecycle()
    val harmonicExciterIntensity by dspManager.harmonicExciterIntensity.collectAsStateWithLifecycle()

    val loudnessEnabled by dspManager.loudnessEnabled.collectAsStateWithLifecycle()
    val loudnessAmount by dspManager.loudnessAmount.collectAsStateWithLifecycle()
    val loudnessReferencePhon by dspManager.loudnessReferencePhon.collectAsStateWithLifecycle()

    val peqEnabled by dspManager.peqEnabled.collectAsStateWithLifecycle()
    val peqBandStates by dspManager.peqBandStates.collectAsStateWithLifecycle()

    val preGainDb by dspManager.preGainDb.collectAsStateWithLifecycle()
    val postGainDb by dspManager.postGainDb.collectAsStateWithLifecycle()
    val preciseGainStaging by dspManager.preciseGainStaging.collectAsStateWithLifecycle()
    val gainBudgetDb by dspManager.gainBudgetDb.collectAsStateWithLifecycle()
    val headroomMakeupDb by dspManager.headroomMakeupDb.collectAsStateWithLifecycle()
    val rustPeqState by dspManager.rustPeqState.collectAsStateWithLifecycle()
    val customRustPresets by dspManager.customRustPresets.collectAsStateWithLifecycle()
    val rustBuiltinPresets = remember { dspManager.rustBuiltinPresets }

    var showImportDialog by remember { mutableStateOf(false) }
    var showAutoEqImportDialog by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var showAdvancedSettings by rememberSaveable { mutableStateOf(false) }

    val controlsInteractive = masterEnabled && !bitPerfectMode

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.orca.bgCanvas)
            .animatedStatusBarsPadding()
            .landscapeSafeHorizontalPadding()
    ) {
        EqHeaderBar(onNavigateBack = onNavigateBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            EqMasterToggleCard(
                masterEnabled = masterEnabled,
                bitPerfectMode = bitPerfectMode,
                isAttached = isAttached,
                attachError = attachError,
                routeContext = routeContext,
                onToggle = { dspManager.setMasterEnabled(it) },
                onDisableBitPerfect = userPreferencesManager?.let { prefsMgr ->
                    {
                        prefsMgr.bitPerfectMode = false
                        dspManager.setMasterEnabled(true)
                        Toast.makeText(context, "Switched to Rust Parametric EQ / DSP Mode", Toast.LENGTH_SHORT).show()
                    }
                }
            )

            // Always-accessible 32-Bit Float Rust 10-Band Parametric EQ & 29-IEM Library
            RustPeqControlCard(
                bitPerfectMode = bitPerfectMode,
                state = rustPeqState,
                builtinPresets = rustBuiltinPresets,
                customPresets = customRustPresets,
                onSwitchToRustMode = userPreferencesManager?.let { prefsMgr ->
                    {
                        prefsMgr.bitPerfectMode = false
                        dspManager.setRustPeqEnabled(true)
                        Toast.makeText(context, "Switched to Rust Parametric EQ / DSP Mode", Toast.LENGTH_SHORT).show()
                    }
                },
                onToggleEnabled = { dspManager.setRustPeqEnabled(it) },
                onSelectPreset = { dspManager.selectRustPreset(it) },
                onDuplicateAndCustomize = {
                    val created = dspManager.duplicateCurrentRustPreset()
                    Toast.makeText(context, "Duplicated \"${created.name}\" for editing", Toast.LENGTH_SHORT).show()
                },
                onDeleteCustomPreset = { id -> dspManager.deleteCustomRustPreset(id) },
                onPreampChange = { dspManager.setRustPreampDb(it) },
                onUpdateBand = { idx, b -> dspManager.updateRustBand(idx, b) },
                onOpenAutoEqImport = { showAutoEqImportDialog = true },
                onExportAutoEq = {
                    val txt = dspManager.exportActiveRustPresetTxt()
                    clipboardManager.setText(AnnotatedString(txt))
                    Toast.makeText(context, "Copied Equalizer APO AutoEQ preset to clipboard", Toast.LENGTH_SHORT).show()
                },
            )

            val contentAlpha by animateFloatAsState(
                targetValue = if (controlsInteractive) 1f else if (OrcaChrome.lightMode) 0.91f else 0.42f,
                animationSpec = tween(durationMillis = 250),
                label = "contentAlpha"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = contentAlpha }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    EqPresetChipsRow(
                        selectedPresetName = selectedPresetName,
                        customPresets = savedPresets,
                        enabled = controlsInteractive,
                        onSelectPreset = { dspManager.setPreset(it) },
                        onDeleteCustomPreset = { dspManager.deleteCustomPreset(it) },
                        onOpenSaveDialog = { showSavePresetDialog = true },
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(OrcaChrome.neutral(Color(0xFF0D0E12), MaterialTheme.orca.bgSurfaceElevated))
                            .border(1.dp, OrcaChrome.ink.copy(alpha = 0.1f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        InteractiveCurve(
                            bandGains = bandGains,
                            effectiveCurveDb = netPreEqCurveDb,
                            enabled = controlsInteractive
                        )
                    }

                    EqBandSlidersCard(
                        bandGains = bandGains,
                        enabled = controlsInteractive,
                        onReset = { dspManager.setPreset(SavedEqPreset("Flat", FloatArray(EqBands.count) { 0f })) },
                        onBandGainChange = { band, gain -> dspManager.setBandGain(band, gain) }
                    )

                    EqAnalogBassCard(
                        masterEnabled = controlsInteractive,
                        enabled = analogBassEnabled,
                        drive = analogBassDrive,
                        warmth = analogBassWarmth,
                        pultecBoost = analogBassPultecBoost,
                        pultecCut = analogBassPultecCut,
                        onEnabledChange = { dspManager.setAnalogBassEnabled(it) },
                        onDriveChange = { dspManager.setAnalogBassDrive(it) },
                        onWarmthChange = { dspManager.setAnalogBassWarmth(it) },
                        onPultecBoostChange = { dspManager.setAnalogBassPultecBoost(it) },
                        onPultecCutChange = { dspManager.setAnalogBassPultecCut(it) }
                    )

                    EqCardContainer {
                        Text(
                            text = "Dynamic Bass (DBFB)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                            color = OrcaChrome.ink
                        )
                        Text(
                            text = "Frequency-dependent bass reinforcement",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        EqModeSelectorRow(
                            options = DbfbMode.entries,
                            selected = dbfbMode,
                            enabled = controlsInteractive,
                            labelOf = { it.displayName },
                            fontSize = 13.sp,
                            onSelect = { dspManager.setDbfbMode(it) }
                        )
                    }

                    EqCardContainer {
                        EqToggleHeader(
                            title = "HDR Dynamics",
                            subtitle = "Multi-band dynamic range expansion & clarity",
                            checked = hdrDynamicsEnabled,
                            switchEnabled = controlsInteractive,
                            onCheckedChange = { dspManager.setHdrDynamicsEnabled(it) }
                        )
                        AnimatedVisibility(visible = hdrDynamicsEnabled) {
                            Column(modifier = Modifier.padding(top = 12.dp)) {
                                EqModeSelectorRow(
                                    options = HdrMode.entries,
                                    selected = hdrMode,
                                    enabled = controlsInteractive && hdrDynamicsEnabled,
                                    labelOf = { it.displayName },
                                    fontSize = 13.sp,
                                    onSelect = { dspManager.setHdrMode(it) }
                                )
                            }
                        }
                    }

                    EqCardContainer {
                        Text(
                            text = "Surround+",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                            color = OrcaChrome.ink
                        )
                        Text(
                            text = surroundMode.tagline,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        EqModeSelectorRow(
                            options = SurroundMode.entries,
                            selected = surroundMode,
                            enabled = controlsInteractive,
                            labelOf = { it.displayName },
                            fontSize = 11.5.sp,
                            onSelect = { dspManager.setSurroundMode(it) }
                        )
                    }

                    EqToggleIntensityCard(
                        title = "Tube Warmth",
                        subtitle = "Soft-knee analog saturation character",
                        sliderLabel = "Warmth Intensity",
                        checked = tubeWarmthEnabled,
                        value = tubeWarmthIntensity,
                        masterEnabled = controlsInteractive,
                        onCheckedChange = { dspManager.setTubeWarmthEnabled(it) },
                        onValueChange = { dspManager.setTubeWarmthIntensity(it) }
                    )

                    EqToggleIntensityCard(
                        title = "Mobile Bass",
                        subtitle = "Speaker excursion protection & bass lift",
                        sliderLabel = "Enhancement Intensity",
                        checked = mobileBassEnabled,
                        value = mobileBassIntensity,
                        masterEnabled = controlsInteractive,
                        onCheckedChange = { dspManager.setMobileBassEnabled(it) },
                        onValueChange = { dspManager.setMobileBassIntensity(it) }
                    )

                    EqGainHeadroomCard(
                        masterEnabled = controlsInteractive,
                        preGainDb = preGainDb,
                        postGainDb = postGainDb,
                        onPreGainChange = { dspManager.setPreGain(it) },
                        onPostGainChange = { dspManager.setPostGain(it) },
                    )

                    // Advanced Settings Toggle Button & All Newly Added Features
                    EqAdvancedSettingsButton(
                        expanded = showAdvancedSettings,
                        onToggle = { showAdvancedSettings = !showAdvancedSettings }
                    )

                    AnimatedVisibility(
                        visible = showAdvancedSettings,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            EqOutputEarbudsCard(
                                enabled = controlsInteractive,
                                routeContext = routeContext,
                                autoDeviceProfile = autoDeviceProfile,
                                selectedDeviceType = deviceType,
                                effectiveDeviceType = effectiveDeviceType,
                                qualityTier = deviceQualityTier,
                                crossfeedEnabled = crossfeedEnabled,
                                crossfeedStrength = crossfeedStrength,
                                sbcModeEnabled = sbcModeEnabled,
                                onSelectAuto = { dspManager.setAutoDeviceProfile(true) },
                                onSelectDeviceType = { dspManager.setDeviceType(it) },
                                onQualityTierChange = { dspManager.setDeviceQualityTier(it) },
                                onCrossfeedToggle = { dspManager.setCrossfeedEnabled(it) },
                                onCrossfeedStrengthChange = { dspManager.setCrossfeedStrength(it) },
                                onSbcToggle = { dspManager.setSbcModeEnabled(it) },
                            )

                            EqCardContainer {
                                Text(
                                    text = "Analog Bass Fine-Tuning",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                                    color = OrcaChrome.ink
                                )
                                Text(
                                    text = "Pultec center frequency & analog knee drift",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Pultec Low Frequency",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OrcaChrome.neutral(Color(0xFFD1D5DB), MaterialTheme.orca.textSecondary)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                EqModeSelectorRow(
                                    options = listOf(0, 1, 2, 3),
                                    selected = analogBassPultecFreqIndex,
                                    enabled = controlsInteractive && analogBassEnabled,
                                    labelOf = { idx -> "${AnalogBassEngine.PULTEC_FREQUENCIES[idx].toInt()} Hz" },
                                    fontSize = 12.sp,
                                    onSelect = { dspManager.setAnalogBassPultecFreqIndex(it) }
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                DspSliderRow(
                                    label = "Analog Drift (Knee)",
                                    value = analogBassDrift,
                                    enabled = controlsInteractive && analogBassEnabled,
                                    onValueChange = { dspManager.setAnalogBassDrift(it) }
                                )
                            }

                            EqCardContainer {
                                EqToggleHeader(
                                    title = "Hi-Res Air Expansion",
                                    subtitle = "Extended 5.2–20 kHz shimmer and studio detail",
                                    checked = hiResEnabled,
                                    switchEnabled = controlsInteractive,
                                    onCheckedChange = { dspManager.setHiResEnabled(it) }
                                )
                            }

                            EqToggleIntensityCard(
                                title = "Harmonic Exciter",
                                subtitle = "2–8 kHz vocal presence and crisp instrument clarity",
                                sliderLabel = "Clarity Lift",
                                checked = harmonicExciterEnabled,
                                value = harmonicExciterIntensity,
                                masterEnabled = controlsInteractive,
                                onCheckedChange = { dspManager.setHarmonicExciterEnabled(it) },
                                onValueChange = { dspManager.setHarmonicExciterIntensity(it) }
                            )

                            EqLoudnessContourCard(
                                masterEnabled = controlsInteractive,
                                enabled = loudnessEnabled,
                                amount = loudnessAmount,
                                referencePhon = loudnessReferencePhon,
                                volumeFraction = routeContext.volumeFraction,
                                onEnabledChange = { dspManager.setLoudnessEnabled(it) },
                                onAmountChange = { dspManager.setLoudnessAmount(it) },
                                onReferencePhonChange = { dspManager.setLoudnessReferencePhon(it) }
                            )

                            EqParametricEqCard(
                                masterEnabled = controlsInteractive,
                                enabled = peqEnabled,
                                bands = peqBandStates,
                                onEnabledChange = { dspManager.setPeqEnabled(it) },
                                onUpdateBand = { idx, band -> dspManager.setPeqBand(idx, band) },
                                onResetAll = { dspManager.resetPeqBands() }
                            )

                            EqCardContainer {
                                EqToggleHeader(
                                    title = "Precise Gain Staging",
                                    subtitle = "Caps limiter drop at ${DspEngine.MAX_HEADROOM_DB} dB with auto makeup (Budget: ${"%.1f".format(gainBudgetDb)} dB, Makeup: +${"%.1f".format(headroomMakeupDb)} dB)",
                                    checked = preciseGainStaging,
                                    switchEnabled = controlsInteractive,
                                    onCheckedChange = { dspManager.setPreciseGainStaging(it) }
                                )
                            }
                        }
                    }
                }

                if (!controlsInteractive) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    )
                }
            }

            // Always available even when EQ Master is bypassed
            EqBackupRestoreCard(
                dspManager = dspManager,
                onOpenImportDialog = { showImportDialog = true }
            )

            // Bottom Reset All Settings Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(OrcaChrome.neutral(Color(0xFF1A1113), MaterialTheme.orca.bgSurface))
                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.32f), RoundedCornerShape(16.dp))
                    .pressableScale(0.98f, hapticsEnabled = false)
                    .tapHapticClickable { showResetConfirmDialog = true }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = Color(0xFFFCA5A5),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Reset All Equalizer Settings",
                        color = OrcaChrome.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Powered by ORCA Rust Audio Engine",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.4.sp
                    ),
                    color = Color(0xFF6B7280)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
    }

    if (showImportDialog) {
        EqImportBackupDialog(
            dspManager = dspManager,
            onDismiss = { showImportDialog = false }
        )
    }

    if (showSavePresetDialog) {
        EqSavePresetDialog(
            onDismiss = { showSavePresetDialog = false },
            onSave = { name ->
                val ok = dspManager.saveCustomPreset(name)
                if (ok) {
                    Toast.makeText(context, "Saved preset \"$name\"", Toast.LENGTH_SHORT).show()
                    showSavePresetDialog = false
                } else {
                    Toast.makeText(context, "Enter a unique preset name", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showAutoEqImportDialog) {
        RustAutoEqImportDialog(
            onDismiss = { showAutoEqImportDialog = false },
            onImport = { name, rawTxt ->
                val parsed = dspManager.importAutoEqPreset(rawTxt, name)
                if (parsed != null) {
                    Toast.makeText(context, "Imported AutoEQ profile \"${parsed.name}\"", Toast.LENGTH_SHORT).show()
                    showAutoEqImportDialog = false
                } else {
                    Toast.makeText(context, "No valid Equalizer APO / Squig.link filters found", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showResetConfirmDialog) {
        EqResetConfirmDialog(
            onDismiss = { showResetConfirmDialog = false },
            onConfirm = {
                dspManager.resetAllSettings()
                showResetConfirmDialog = false
                Toast.makeText(context, "All equalizer settings reset", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun EqCardContainer(
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(OrcaChrome.neutral(Color(0xFF161820), MaterialTheme.orca.bgSurface))
            .border(1.dp, OrcaChrome.ink.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
            .padding(padding)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun EqToggleHeader(
    title: String,
    subtitle: String,
    checked: Boolean,
    switchEnabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                color = OrcaChrome.ink
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary)
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = switchEnabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OrcaChrome.onPrimaryButton,
                checkedTrackColor = OrcaChrome.primaryButton
            )
        )
    }
}

@Composable
private fun <T> EqModeSelectorRow(
    options: List<T>,
    selected: T,
    enabled: Boolean,
    labelOf: (T) -> String,
    fontSize: TextUnit,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { mode ->
            val isSelected = selected == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) OrcaChrome.ink else OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated))
                    .clickable(enabled = enabled) { onSelect(mode) }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelOf(mode),
                    fontSize = fontSize,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) OrcaChrome.onPrimaryButton else OrcaChrome.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EqToggleIntensityCard(
    title: String,
    subtitle: String,
    sliderLabel: String,
    checked: Boolean,
    value: Float,
    masterEnabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onValueChange: (Float) -> Unit
) {
    EqCardContainer {
        EqToggleHeader(
            title = title,
            subtitle = subtitle,
            checked = checked,
            switchEnabled = masterEnabled,
            onCheckedChange = onCheckedChange
        )
        AnimatedVisibility(visible = checked) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                DspSliderRow(
                    label = sliderLabel,
                    value = value,
                    enabled = masterEnabled && checked,
                    onValueChange = onValueChange
                )
            }
        }
    }
}

@Composable
private fun EqHeaderBar(onNavigateBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(OrcaChrome.neutral(Color(0xFF161820), MaterialTheme.orca.bgSurface))
                .border(1.dp, OrcaChrome.ink.copy(alpha = 0.15f), CircleShape)
                .clickable { onNavigateBack() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = OrcaChrome.ink,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Text(
            text = "Equalizer",
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            ),
            color = OrcaChrome.ink
        )
    }
}

@Composable
private fun EqMasterToggleCard(
    masterEnabled: Boolean,
    bitPerfectMode: Boolean,
    isAttached: Boolean,
    attachError: String?,
    routeContext: DspRouteContext,
    onToggle: (Boolean) -> Unit,
    onDisableBitPerfect: (() -> Unit)?,
) {
    val statusText = when {
        bitPerfectMode -> "Bit-Perfect active · Equalizer bypassed"
        !masterEnabled -> "Disabled · Pass-through audio (${routeContext.deviceName})"
        isAttached -> "Active · ${routeContext.deviceName}"
        attachError != null -> "Effect unavailable · $attachError"
        else -> "Enabled · Waiting for audio session"
    }
    val statusColor = when {
        bitPerfectMode -> OrcaChrome.neutral(Color(0xFFFBBF24), Color(0xFF805900))
        !masterEnabled -> OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary)
        isAttached -> OrcaChrome.neutral(Color(0xFF6EE7B7), Color(0xFF086343))
        attachError != null -> OrcaChrome.neutral(Color(0xFFFCA5A5), Color(0xFF9B2228))
        else -> OrcaChrome.neutral(Color(0xFF93C5FD), Color(0xFF295B96))
    }

    EqCardContainer(padding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "Equalizer",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    ),
                    color = OrcaChrome.ink
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = statusColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Switch(
                checked = masterEnabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = OrcaChrome.onPrimaryButton,
                    checkedTrackColor = OrcaChrome.primaryButton,
                    uncheckedThumbColor = OrcaChrome.muted,
                    uncheckedTrackColor = Color(0xFF22242B)
                )
            )
        }

        if (bitPerfectMode && onDisableBitPerfect != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF59E0B).copy(alpha = 0.14f))
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onDisableBitPerfect)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Disable Bit-Perfect Mode to use Equalizer",
                    color = OrcaChrome.neutral(Color(0xFFFDE68A), Color(0xFF805900)),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun EqPresetChipsRow(
    selectedPresetName: String,
    customPresets: List<SavedEqPreset>,
    enabled: Boolean,
    onSelectPreset: (SavedEqPreset) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onOpenSaveDialog: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OrcaDspManager.BUILT_IN_PRESETS.forEach { preset ->
            val isSelected = selectedPresetName == preset.name
            PresetChip(
                name = preset.name,
                isSelected = isSelected,
                enabled = enabled,
                onClick = { onSelectPreset(preset) },
                onDelete = null
            )
        }
        customPresets.forEach { preset ->
            val isSelected = selectedPresetName == preset.name
            PresetChip(
                name = preset.name,
                isSelected = isSelected,
                enabled = enabled,
                onClick = { onSelectPreset(preset) },
                onDelete = { onDeleteCustomPreset(preset.name) }
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(OrcaChrome.neutral(Color(0xFF1A1C24), MaterialTheme.orca.bgSurfaceElevated))
                .border(1.dp, OrcaChrome.ink.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                .clickable(enabled = enabled, onClick = onOpenSaveDialog)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = OrcaChrome.ink, modifier = Modifier.size(15.dp))
                Text(
                    text = "Save",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                    color = OrcaChrome.ink
                )
            }
        }
    }
}

@Composable
private fun PresetChip(
    name: String,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) OrcaChrome.ink else OrcaChrome.neutral(Color(0xFF1A1C24), MaterialTheme.orca.bgSurfaceElevated))
            .border(
                1.dp,
                if (isSelected) OrcaChrome.ink else OrcaChrome.ink.copy(alpha = 0.1f),
                RoundedCornerShape(12.dp)
            )
            .pressableScale(if (enabled) 0.95f else 1f, hapticsEnabled = false)
            .tapHapticClickable(enabled = enabled, onClick = onClick)
            .padding(
                start = 14.dp,
                end = if (onDelete != null) 8.dp else 14.dp,
                top = 8.dp,
                bottom = 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp
            ),
            color = if (isSelected) OrcaChrome.onPrimaryButton else OrcaChrome.ink
        )
        if (onDelete != null) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Delete $name",
                tint = if (isSelected) OrcaChrome.onPrimaryButton.copy(alpha = 0.82f)
                else OrcaChrome.neutral(Color(0xFF9CA3AF), MaterialTheme.orca.textSecondary),
                modifier = Modifier
                    .size(14.dp)
                    .clickable(enabled = enabled, onClick = onDelete)
            )
        }
    }
}

@Composable
private fun EqBandSlidersCard(
    bandGains: FloatArray,
    enabled: Boolean,
    onReset: () -> Unit,
    onBandGainChange: (Int, Float) -> Unit
) {
    val performHaptic = com.orca.music.core.components.rememberOrcaHaptics()
    val bandFillBrush = remember {
        Brush.verticalGradient(listOf(OrcaChrome.ink, OrcaChrome.ink.copy(alpha = 0.4f)))
    }
    EqCardContainer {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Frequency Bands (15-Band)",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                color = OrcaChrome.ink
            )
            Text(
                text = "Reset",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp),
                color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = enabled, onClick = onReset)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            for (i in 0 until EqBands.count) {
                val gain = bandGains.getOrNull(i) ?: 0f
                val label = EqBands.labels[i]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(36.dp)
                ) {
                    Text(
                        text = if (gain >= 0f) "+${"%.1f".format(gain)}" else "%.1f".format(gain),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (gain != 0f) OrcaChrome.ink else OrcaChrome.muted
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .height(120.dp)
                            .width(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated))
                            .pointerInput(i, enabled) {
                                if (!enabled) return@pointerInput
                                val heightPx = size.height.toFloat().coerceAtLeast(1f)
                                detectTapGestures(
                                    onDoubleTap = {
                                        performHaptic(com.orca.music.core.components.HapticProfile.CONFIRM)
                                        onBandGainChange(i, 0f)
                                    },
                                    onTap = { pos ->
                                        val fraction = 1f - (pos.y.coerceIn(0f, heightPx) / heightPx)
                                        val snapped = round((-12f + fraction * 24f) * 2f) / 2f
                                        performHaptic(com.orca.music.core.components.HapticProfile.TICK)
                                        onBandGainChange(i, snapped)
                                    }
                                )
                            }
                            .pointerInput(i, enabled) {
                                if (!enabled) return@pointerInput
                                val heightPx = size.height.toFloat().coerceAtLeast(1f)
                                detectVerticalDragGestures { change, _ ->
                                    change.consume()
                                    val fraction = 1f - (change.position.y.coerceIn(0f, heightPx) / heightPx)
                                    val snapped = round((-12f + fraction * 24f) * 2f) / 2f
                                    onBandGainChange(i, snapped)
                                }
                            },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val fraction = ((gain + 12f) / 24f).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(fraction)
                                .background(bandFillBrush)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = OrcaChrome.neutral(Color(0xFFD1D5DB), MaterialTheme.orca.textSecondary)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
        }
    }
}

@Composable
private fun EqOutputEarbudsCard(
    enabled: Boolean,
    routeContext: DspRouteContext,
    autoDeviceProfile: Boolean,
    selectedDeviceType: DeviceType,
    effectiveDeviceType: DeviceType,
    qualityTier: Float,
    crossfeedEnabled: Boolean,
    crossfeedStrength: Float,
    sbcModeEnabled: Boolean,
    onSelectAuto: () -> Unit,
    onSelectDeviceType: (DeviceType) -> Unit,
    onQualityTierChange: (Float) -> Unit,
    onCrossfeedToggle: (Boolean) -> Unit,
    onCrossfeedStrengthChange: (Float) -> Unit,
    onSbcToggle: (Boolean) -> Unit,
) {
    EqCardContainer {
        Text(
            text = "Output & Earbuds Profile",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
            color = OrcaChrome.ink
        )
        Text(
            text = "Route: ${routeContext.deviceName} · Active curve: ${effectiveDeviceType.displayName}",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary)
        )
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DeviceProfileChip(
                label = "Auto",
                selected = autoDeviceProfile,
                enabled = enabled,
                onClick = onSelectAuto
            )
            DeviceType.entries.forEach { type ->
                DeviceProfileChip(
                    label = when (type) {
                        DeviceType.Iem -> "Earbuds / IEM"
                        DeviceType.CompactSpeaker -> "Phone Speaker"
                        else -> type.displayName
                    },
                    selected = !autoDeviceProfile && selectedDeviceType == type,
                    enabled = enabled,
                    onClick = { onSelectDeviceType(type) }
                )
            }
        }

        if (effectiveDeviceType != DeviceType.General) {
            Spacer(modifier = Modifier.height(12.dp))
            DspSliderRow(
                label = "Driver Quality Tier (Budget -> Flagship)",
                value = qualityTier,
                enabled = enabled,
                onValueChange = onQualityTierChange
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 10.dp),
            color = OrcaChrome.ink.copy(alpha = 0.08f)
        )

        EqToggleHeader(
            title = "Crossfeed (Earbuds / Headphones)",
            subtitle = "Softens hard-panned stereo separation for natural listening",
            checked = crossfeedEnabled,
            switchEnabled = enabled,
            onCheckedChange = onCrossfeedToggle
        )
        AnimatedVisibility(visible = crossfeedEnabled) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                DspSliderRow(
                    label = "Crossfeed Blend",
                    value = crossfeedStrength,
                    enabled = enabled && crossfeedEnabled,
                    onValueChange = onCrossfeedStrengthChange
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 10.dp),
            color = OrcaChrome.ink.copy(alpha = 0.08f)
        )

        EqToggleHeader(
            title = "Bluetooth SBC Conditioning",
            subtitle = if (routeContext.isBluetooth) {
                "Active on Bluetooth · Reduces high-band codec shimmer"
            } else {
                "Standby · Automatically activates when Bluetooth earbuds connect"
            },
            checked = sbcModeEnabled,
            switchEnabled = enabled,
            onCheckedChange = onSbcToggle
        )
    }
}

@Composable
private fun DeviceProfileChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) OrcaChrome.ink else OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) OrcaChrome.onPrimaryButton else OrcaChrome.ink,
            maxLines = 1
        )
    }
}

@Composable
private fun EqAnalogBassCard(
    masterEnabled: Boolean,
    enabled: Boolean,
    drive: Float,
    warmth: Float,
    pultecBoost: Float,
    pultecCut: Float,
    onEnabledChange: (Boolean) -> Unit,
    onDriveChange: (Float) -> Unit,
    onWarmthChange: (Float) -> Unit,
    onPultecBoostChange: (Float) -> Unit,
    onPultecCutChange: (Float) -> Unit
) {
    EqCardContainer {
        EqToggleHeader(
            title = "Analog Bass",
            subtitle = "Harmonic tube warmth & Pultec low-end curve",
            checked = enabled,
            switchEnabled = masterEnabled,
            onCheckedChange = onEnabledChange
        )
        AnimatedVisibility(
            visible = enabled,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DspSliderRow("Drive (Harmonics)", drive, masterEnabled && enabled, onDriveChange)
                DspSliderRow("Warmth (Even-Order)", warmth, masterEnabled && enabled, onWarmthChange)
                DspSliderRow("Pultec Boost (Low-end)", pultecBoost, masterEnabled && enabled, onPultecBoostChange)
                DspSliderRow("Pultec Cut (Resonance)", pultecCut, masterEnabled && enabled, onPultecCutChange)
            }
        }
    }
}

@Composable
private fun EqAdvancedSettingsButton(
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    EqCardContainer(padding = 0.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "Advanced Settings",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                    color = OrcaChrome.ink
                )
                Text(
                    text = "Earbuds profile, Crossfeed, SBC, Hi-Res, Exciter, Loudness & PEQ",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse Advanced Settings" else "Expand Advanced Settings",
                tint = OrcaChrome.ink
            )
        }
    }
}

@Composable
private fun EqLoudnessContourCard(
    masterEnabled: Boolean,
    enabled: Boolean,
    amount: Float,
    referencePhon: Float,
    volumeFraction: Float,
    onEnabledChange: (Boolean) -> Unit,
    onAmountChange: (Float) -> Unit,
    onReferencePhonChange: (Float) -> Unit,
) {
    EqCardContainer {
        EqToggleHeader(
            title = "Loudness Contour (ISO 226)",
            subtitle = "Preserves deep bass and air at lower volume levels (${(volumeFraction * 100).roundToInt()}% vol)",
            checked = enabled,
            switchEnabled = masterEnabled,
            onCheckedChange = onEnabledChange
        )
        AnimatedVisibility(visible = enabled) {
            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DspSliderRow(
                    label = "Compensation Amount",
                    value = amount,
                    enabled = masterEnabled && enabled,
                    onValueChange = onAmountChange
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Reference Level", style = MaterialTheme.typography.bodySmall, color = OrcaChrome.neutral(Color(0xFFD1D5DB), MaterialTheme.orca.textSecondary))
                        Text("${referencePhon.roundToInt()} phon", style = MaterialTheme.typography.bodySmall, color = OrcaChrome.ink)
                    }
                    Slider(
                        value = referencePhon,
                        onValueChange = onReferencePhonChange,
                        valueRange = 60f..LoudnessContour.MAX_PHON,
                        enabled = masterEnabled && enabled,
                        colors = sliderColors()
                    )
                }
            }
        }
    }
}

@Composable
private fun EqParametricEqCard(
    masterEnabled: Boolean,
    enabled: Boolean,
    bands: List<DigitalFilterEngine.BiquadBandState>,
    onEnabledChange: (Boolean) -> Unit,
    onUpdateBand: (Int, DigitalFilterEngine.FilterBand) -> Unit,
    onResetAll: () -> Unit,
) {
    var selectedIndex by remember { mutableIntStateOf(0) }
    val activeBand = bands.getOrNull(selectedIndex) ?: DigitalFilterEngine.defaultBand(0).let {
        DigitalFilterEngine.BiquadBandState(0, it.type, it.frequencyHz, it.gainDb, it.q, it.enabled)
    }

    EqCardContainer {
        EqToggleHeader(
            title = "Parametric EQ (16-Band)",
            subtitle = "Precision biquad filters with selectable Frequency, Q & Type",
            checked = enabled,
            switchEnabled = masterEnabled,
            onCheckedChange = onEnabledChange
        )
        AnimatedVisibility(visible = enabled) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Band ${selectedIndex + 1} (${activeBand.frequency.roundToInt()} Hz)",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = OrcaChrome.ink
                    )
                    Text(
                        text = "Reset PEQ",
                        style = MaterialTheme.typography.labelMedium,
                        color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = masterEnabled && enabled, onClick = onResetAll)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // 1..16 Band Selector Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bands.forEach { b ->
                        val isSel = b.index == selectedIndex
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) OrcaChrome.ink else OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated))
                                .clickable(enabled = masterEnabled && enabled) { selectedIndex = b.index }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (b.isEnabled) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isSel) Color(0xFF059669) else Color(0xFF34D399))
                                )
                            }
                            Text(
                                text = "${b.index + 1}",
                                fontSize = 12.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) OrcaChrome.onPrimaryButton else OrcaChrome.ink
                            )
                        }
                    }
                }

                EqToggleHeader(
                    title = "Band ${selectedIndex + 1} Active",
                    subtitle = "Enable this filter stage",
                    checked = activeBand.isEnabled,
                    switchEnabled = masterEnabled && enabled,
                    onCheckedChange = { on ->
                        onUpdateBand(
                            selectedIndex,
                            DigitalFilterEngine.FilterBand(
                                enabled = on,
                                type = activeBand.type,
                                frequencyHz = activeBand.frequency,
                                gainDb = activeBand.gain,
                                q = activeBand.q
                            )
                        )
                    }
                )

                // Filter Type Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DigitalFilterEngine.FilterType.entries.forEach { fType ->
                        val isSel = activeBand.type == fType
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) OrcaChrome.ink else OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated))
                                .clickable(enabled = masterEnabled && enabled) {
                                    onUpdateBand(
                                        selectedIndex,
                                        DigitalFilterEngine.FilterBand(
                                            enabled = true,
                                            type = fType,
                                            frequencyHz = activeBand.frequency,
                                            gainDb = activeBand.gain,
                                            q = activeBand.q
                                        )
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = fType.name,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) OrcaChrome.onPrimaryButton else OrcaChrome.ink
                            )
                        }
                    }
                }

                // Log Frequency Slider (20Hz - 20kHz)
                val logMin = remember { ln(20.0) }
                val logMax = remember { ln(20_000.0) }
                val freqFrac = ((ln(activeBand.frequency.coerceIn(20f, 20_000f).toDouble()) - logMin) / (logMax - logMin))
                    .toFloat().coerceIn(0f, 1f)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Center Frequency", style = MaterialTheme.typography.bodySmall, color = OrcaChrome.neutral(Color(0xFFD1D5DB), MaterialTheme.orca.textSecondary))
                        val freqText = if (activeBand.frequency >= 1000f) {
                            "${"%.2f".format(activeBand.frequency / 1000f)} kHz"
                        } else {
                            "${activeBand.frequency.roundToInt()} Hz"
                        }
                        Text(freqText, style = MaterialTheme.typography.bodySmall, color = OrcaChrome.ink)
                    }
                    Slider(
                        value = freqFrac,
                        onValueChange = { f ->
                            val hz = kotlin.math.exp(logMin + f * (logMax - logMin)).toFloat().coerceIn(20f, 20_000f)
                            onUpdateBand(
                                selectedIndex,
                                DigitalFilterEngine.FilterBand(
                                    enabled = activeBand.isEnabled,
                                    type = activeBand.type,
                                    frequencyHz = hz,
                                    gainDb = activeBand.gain,
                                    q = activeBand.q
                                )
                            )
                        },
                        valueRange = 0f..1f,
                        enabled = masterEnabled && enabled,
                        colors = sliderColors()
                    )
                }

                if (activeBand.type == DigitalFilterEngine.FilterType.Peak ||
                    activeBand.type == DigitalFilterEngine.FilterType.LowShelf ||
                    activeBand.type == DigitalFilterEngine.FilterType.HighShelf
                ) {
                    DspDbSliderRow(
                        label = "Filter Gain",
                        valueDb = activeBand.gain,
                        enabled = masterEnabled && enabled,
                        onValueChange = { g ->
                            val snapped = round(g * 4f) / 4f
                            onUpdateBand(
                                selectedIndex,
                                DigitalFilterEngine.FilterBand(
                                    enabled = true,
                                    type = activeBand.type,
                                    frequencyHz = activeBand.frequency,
                                    gainDb = snapped,
                                    q = activeBand.q
                                )
                            )
                        }
                    )
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Bandwidth (Q)", style = MaterialTheme.typography.bodySmall, color = OrcaChrome.neutral(Color(0xFFD1D5DB), MaterialTheme.orca.textSecondary))
                        Text("${"%.2f".format(activeBand.q)}", style = MaterialTheme.typography.bodySmall, color = OrcaChrome.ink)
                    }
                    Slider(
                        value = activeBand.q,
                        onValueChange = { q ->
                            val snapped = (round(q * 20f) / 20f).coerceIn(DigitalFilterEngine.MIN_Q, DigitalFilterEngine.MAX_Q)
                            onUpdateBand(
                                selectedIndex,
                                DigitalFilterEngine.FilterBand(
                                    enabled = activeBand.isEnabled,
                                    type = activeBand.type,
                                    frequencyHz = activeBand.frequency,
                                    gainDb = activeBand.gain,
                                    q = snapped
                                )
                            )
                        },
                        valueRange = DigitalFilterEngine.MIN_Q..DigitalFilterEngine.MAX_Q,
                        enabled = masterEnabled && enabled,
                        colors = sliderColors()
                    )
                }
            }
        }
    }
}

@Composable
private fun EqGainHeadroomCard(
    masterEnabled: Boolean,
    preGainDb: Float,
    postGainDb: Float,
    onPreGainChange: (Float) -> Unit,
    onPostGainChange: (Float) -> Unit,
) {
    EqCardContainer {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Gain & Headroom",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                color = OrcaChrome.ink
            )
            DspDbSliderRow("Pre-Gain", preGainDb, masterEnabled, onPreGainChange)
            DspDbSliderRow("Post-Gain", postGainDb, masterEnabled, onPostGainChange)
        }
    }
}

@Composable
private fun EqBackupRestoreCard(
    dspManager: OrcaDspManager,
    onOpenImportDialog: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    EqCardContainer {
        Text(
            text = "Backup & Restore",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
            color = OrcaChrome.ink
        )
        Text(
            text = "Save and import your complete equalizer & device profile configuration",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(OrcaChrome.ink.copy(alpha = 0.1f))
                    .clickable {
                        val json = dspManager.exportBackupJson()
                        clipboardManager.setText(AnnotatedString(json))
                        Toast.makeText(context, "Copied equalizer settings to clipboard!", Toast.LENGTH_SHORT).show()
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = OrcaChrome.ink, modifier = Modifier.size(16.dp))
                    Text("Export (Copy)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = OrcaChrome.ink)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(OrcaChrome.ink.copy(alpha = 0.1f))
                    .clickable {
                        val clipText = clipboardManager.getText()?.text
                        if (!clipText.isNullOrBlank() && clipText.contains("sessionState")) {
                            val ok = dspManager.importBackupJson(clipText)
                            Toast.makeText(
                                context,
                                if (ok) "Equalizer settings restored from clipboard!" else "Failed to parse clipboard JSON",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            onOpenImportDialog()
                        }
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, tint = OrcaChrome.ink, modifier = Modifier.size(16.dp))
                    Text("Import JSON", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = OrcaChrome.ink)
                }
            }
        }
    }
}

@Composable
private fun EqResetConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(OrcaChrome.background)
                    .border(1.dp, OrcaChrome.ink.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Reset Equalizer?",
                    color = OrcaChrome.ink,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Normal
                )
                Text(
                    text = "Reset all bands, presets, and audio effects to default?",
                    color = OrcaChrome.ink.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EqLiquidGlassPillButton(
                        text = "Cancel",
                        fillColor = OrcaChrome.ink.copy(alpha = 0.08f),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    EqLiquidGlassPillButton(
                        text = "Sure",
                        fillColor = OrcaChrome.neutral(Color(0xFFDC2626).copy(alpha = 0.90f), Color(0xFFAD2229)),
                        inkColor = Color.White,
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun EqLiquidGlassPillButton(
    text: String,
    fillColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    inkColor: Color = OrcaChrome.ink,
) {
    val glassStroke = remember(inkColor) {
        Brush.verticalGradient(
            listOf(
                inkColor.copy(alpha = 0.42f),
                inkColor.copy(alpha = 0.14f),
            )
        )
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(fillColor)
            .border(1.dp, glassStroke, CircleShape)
            .pressableScale(0.96f, hapticsEnabled = false)
            .tapHapticClickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = inkColor,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun EqSavePresetDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var presetName by remember { mutableStateOf("") }
    EqDarkInputDialog(
        title = "Save Custom Preset",
        value = presetName,
        onValueChange = { presetName = it },
        placeholder = "Preset name...",
        confirmLabel = "Save",
        singleLine = true,
        onDismiss = onDismiss,
        onConfirm = { onSave(presetName) }
    )
}

@Composable
private fun EqImportBackupDialog(
    dspManager: OrcaDspManager,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var importJsonText by remember { mutableStateOf("") }
    EqDarkInputDialog(
        title = "Paste Backup JSON",
        value = importJsonText,
        onValueChange = { importJsonText = it },
        placeholder = "Paste JSON here...",
        confirmLabel = "Apply",
        singleLine = false,
        onDismiss = onDismiss,
        onConfirm = {
            val ok = dspManager.importBackupJson(importJsonText)
            if (ok) {
                Toast.makeText(context, "Settings restored successfully!", Toast.LENGTH_SHORT).show()
                onDismiss()
            } else {
                Toast.makeText(context, "Invalid JSON format", Toast.LENGTH_SHORT).show()
            }
        }
    )
}

@Composable
private fun EqDarkInputDialog(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    confirmLabel: String,
    singleLine: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val isLandscape = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(OrcaChrome.neutral(Color(0xFF14161D), MaterialTheme.orca.bgSurface))
                    .border(1.dp, OrcaChrome.ink.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(text = title, color = OrcaChrome.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    placeholder = { Text(placeholder, color = OrcaChrome.muted) },
                    singleLine = singleLine,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = OrcaChrome.ink,
                        unfocusedTextColor = OrcaChrome.ink,
                        focusedBorderColor = OrcaChrome.ink.copy(alpha = 0.55f),
                        unfocusedBorderColor = OrcaChrome.ink.copy(alpha = 0.2f),
                        cursorColor = OrcaChrome.ink,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (singleLine) Modifier else Modifier.height(if (isLandscape) 96.dp else 140.dp)
                        )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = OrcaChrome.neutral(Color(0xFF9CA3AF), MaterialTheme.orca.textSecondary))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onConfirm) {
                        Text(confirmLabel, color = OrcaChrome.ink, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveCurve(
    bandGains: FloatArray,
    effectiveCurveDb: FloatArray,
    enabled: Boolean
) {
    val curveColor = if (enabled) Color(0xFF60A5FA) else Color(0xFF6B7280)
    val userPath = remember { Path() }
    val fillPath = remember { Path() }
    val netPath = remember { Path() }
    val dashedStroke = remember {
        PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        val scaleY = (midY - 10f) / 12f

        // 0 dB center line + +/-6 dB guides
        drawLine(
            color = OrcaChrome.ink.copy(alpha = 0.15f),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.dp.toPx()
        )
        val guide6 = 6f * scaleY
        drawLine(
            color = OrcaChrome.ink.copy(alpha = 0.06f),
            start = Offset(0f, midY - guide6),
            end = Offset(w, midY - guide6),
            strokeWidth = 0.5.dp.toPx()
        )
        drawLine(
            color = OrcaChrome.ink.copy(alpha = 0.06f),
            start = Offset(0f, midY + guide6),
            end = Offset(w, midY + guide6),
            strokeWidth = 0.5.dp.toPx()
        )

        // Subtle net effective DSP response curve (includes Device, Surround, Crossfeed, Loudness, SBC, PEQ)
        netPath.reset()
        for (i in 0 until EqBands.count) {
            val g = (effectiveCurveDb.getOrNull(i) ?: 0f).coerceIn(-12f, 12f)
            val x = (i.toFloat() / (EqBands.count - 1).toFloat()) * w
            val y = midY - g * scaleY
            if (i == 0) netPath.moveTo(x, y) else netPath.lineTo(x, y)
        }
        drawPath(
            path = netPath,
            color = OrcaChrome.ink.copy(alpha = if (enabled) 0.28f else 0.12f),
            style = Stroke(width = 1.5.dp.toPx(), pathEffect = dashedStroke)
        )

        userPath.reset()
        fillPath.reset()
        val firstGain = (bandGains.getOrNull(0) ?: 0f).coerceIn(-12f, 12f)
        val firstY = midY - firstGain * scaleY
        userPath.moveTo(0f, firstY)
        fillPath.moveTo(0f, midY)
        fillPath.lineTo(0f, firstY)

        var prevX = 0f
        var prevY = firstY
        for (i in 1 until EqBands.count) {
            val gain = (bandGains.getOrNull(i) ?: 0f).coerceIn(-12f, 12f)
            val x = (i.toFloat() / (EqBands.count - 1).toFloat()) * w
            val y = midY - gain * scaleY
            val cx = (prevX + x) / 2f
            userPath.cubicTo(cx, prevY, cx, y, x, y)
            fillPath.cubicTo(cx, prevY, cx, y, x, y)
            prevX = x
            prevY = y
        }

        fillPath.lineTo(w, midY)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(curveColor.copy(alpha = 0.25f), Color.Transparent),
                startY = 0f,
                endY = h
            )
        )
        drawPath(
            path = userPath,
            color = curveColor,
            style = Stroke(width = 2.5.dp.toPx())
        )
        for (i in 0 until EqBands.count) {
            val gain = (bandGains.getOrNull(i) ?: 0f).coerceIn(-12f, 12f)
            val x = (i.toFloat() / (EqBands.count - 1).toFloat()) * w
            val y = midY - gain * scaleY
            drawCircle(
                color = OrcaChrome.ink,
                radius = 3.dp.toPx(),
                center = Offset(x, y)
            )
        }
    }
}

@Composable
private fun sliderColors() = SliderDefaults.colors(
    thumbColor = OrcaChrome.ink,
    activeTrackColor = OrcaChrome.ink,
    inactiveTrackColor = Color(0xFF2E313D),
    disabledThumbColor = Color(0xFF4B5563),
    disabledActiveTrackColor = Color(0xFF4B5563),
    disabledInactiveTrackColor = Color(0xFF1F222A)
)

@Composable
private fun DspSliderRow(
    label: String,
    value: Float,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = OrcaChrome.neutral(if (enabled) Color(0xFFD1D5DB) else Color(0xFF6B7280), MaterialTheme.orca.textSecondary))
            Text(text = "${(value * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = if (enabled) OrcaChrome.ink else OrcaChrome.neutral(Color(0xFF6B7280), MaterialTheme.orca.textSecondary))
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            enabled = enabled,
            colors = sliderColors()
        )
    }
}

@Composable
private fun DspDbSliderRow(
    label: String,
    valueDb: Float,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = OrcaChrome.neutral(if (enabled) Color(0xFFD1D5DB) else Color(0xFF6B7280), MaterialTheme.orca.textSecondary))
            Text(
                text = if (valueDb >= 0f) "+${"%.1f".format(valueDb)} dB" else "${"%.1f".format(valueDb)} dB",
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) OrcaChrome.ink else OrcaChrome.neutral(Color(0xFF6B7280), MaterialTheme.orca.textSecondary)
            )
        }
        Slider(
            value = valueDb,
            onValueChange = onValueChange,
            valueRange = -12f..12f,
            enabled = enabled,
            colors = sliderColors()
        )
    }
}

@Composable
private fun RustPeqControlCard(
    bitPerfectMode: Boolean,
    state: OrcaDspManager.RustPeqUiState,
    builtinPresets: List<RustPeqPreset>,
    customPresets: List<RustPeqPreset>,
    onSwitchToRustMode: (() -> Unit)?,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (RustPeqPreset) -> Unit,
    onDuplicateAndCustomize: () -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onPreampChange: (Float) -> Unit,
    onUpdateBand: (Int, RustPeqBand) -> Unit,
    onOpenAutoEqImport: () -> Unit,
    onExportAutoEq: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedBrand by remember { mutableStateOf("All") }
    var selectedBandIndex by remember { mutableIntStateOf(0) }

    val brands = remember(builtinPresets, customPresets) {
        val list = mutableListOf("All")
        if (customPresets.isNotEmpty()) list.add("Custom")
        builtinPresets.map { it.brand }.distinct().forEach { list.add(it) }
        list
    }
    val allPresets = remember(builtinPresets, customPresets) {
        customPresets + builtinPresets
    }
    val filteredPresets = remember(allPresets, searchQuery, selectedBrand) {
        allPresets.filter { preset ->
            val brandOk = selectedBrand == "All" || preset.brand.equals(selectedBrand, ignoreCase = true)
            val q = searchQuery.trim()
            val queryOk = q.isEmpty() ||
                preset.name.contains(q, ignoreCase = true) ||
                preset.brand.contains(q, ignoreCase = true)
            brandOk && queryOk
        }
    }

    val peqInteractive = !bitPerfectMode && state.enabled
    val activeBand = state.bands.getOrNull(selectedBandIndex) ?: RustPeqBand()

    EqCardContainer {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Rust 10-Band Parametric EQ",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.5.sp),
                    color = OrcaChrome.ink
                )
                Text(
                    text = if (bitPerfectMode) {
                        "Bypassed while Bit-Perfect USB Direct is active"
                    } else {
                        "f64 RBJ Biquads · Float32 · ${state.activePresetName}"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (bitPerfectMode && onSwitchToRustMode != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(OrcaChrome.ink)
                        .clickable(onClick = onSwitchToRustMode)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Use Rust PEQ", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = OrcaChrome.onPrimaryButton)
                }
            } else {
                Switch(
                    checked = state.enabled,
                    onCheckedChange = onToggleEnabled,
                    enabled = !bitPerfectMode,
                )
            }
        }

        AnimatedVisibility(visible = state.enabled && !bitPerfectMode) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text("Search 29+ IEM profiles (e.g. Klean SV, Chu II, Zero:Red)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = null)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    brands.forEach { brand ->
                        val isSel = brand == selectedBrand
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isSel) OrcaChrome.ink
                                    else OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated)
                                )
                                .clickable { selectedBrand = brand }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = brand,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) OrcaChrome.onPrimaryButton else OrcaChrome.ink
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filteredPresets.forEach { preset ->
                        val isSelected = preset.id == state.activePresetId
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) OrcaChrome.ink
                                    else OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated)
                                )
                                .clickable { onSelectPreset(preset) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column {
                                Text(
                                    text = preset.name,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) OrcaChrome.onPrimaryButton else OrcaChrome.ink
                                )
                                Text(
                                    text = "${preset.brand} · Preamp ${"%.1f".format(preset.preampDb)} dB",
                                    fontSize = 10.sp,
                                    color = if (isSelected) {
                                        OrcaChrome.onPrimaryButton.copy(alpha = 0.78f)
                                    } else {
                                        OrcaChrome.neutral(Color(0xFF9E9EA7), MaterialTheme.orca.textSecondary)
                                    }
                                )
                            }
                            if (!preset.isBuiltIn) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete custom preset",
                                    tint = if (isSelected) OrcaChrome.onPrimaryButton else Color(0xFFEF4444),
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeleteCustomPreset(preset.id) }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.isBuiltIn) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(OrcaChrome.ink.copy(alpha = 0.12f))
                                .clickable(onClick = onDuplicateAndCustomize)
                                .padding(vertical = 8.dp, horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Duplicate & Customize",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = OrcaChrome.ink
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(OrcaChrome.ink.copy(alpha = 0.10f))
                            .clickable(onClick = onOpenAutoEqImport)
                            .padding(vertical = 8.dp, horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Import AutoEQ .txt", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = OrcaChrome.ink)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(OrcaChrome.ink.copy(alpha = 0.10f))
                            .clickable(onClick = onExportAutoEq)
                            .padding(vertical = 8.dp, horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Export .txt", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = OrcaChrome.ink)
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Preamp Headroom (Soft Limiter @ > -0.17 dBFS)",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaChrome.neutral(Color(0xFFD1D5DB), MaterialTheme.orca.textSecondary)
                        )
                        Text(
                            text = "${"%.1f".format(state.preampDb)} dB",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = OrcaChrome.ink
                        )
                    }
                    Slider(
                        value = state.preampDb,
                        onValueChange = onPreampChange,
                        valueRange = -6f..0f,
                        enabled = peqInteractive,
                        colors = sliderColors()
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.bands.forEachIndexed { idx, band ->
                        val isSel = idx == selectedBandIndex
                        val hzLabel = if (band.freqHz >= 1000f) "${"%.1f".format(band.freqHz / 1000f)}k" else "${band.freqHz.roundToInt()}"
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSel) OrcaChrome.ink
                                    else OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated)
                                )
                                .clickable { selectedBandIndex = idx }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${idx + 1} · $hzLabel",
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) OrcaChrome.onPrimaryButton else OrcaChrome.ink
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RustFilterType.entries.forEach { ft ->
                        val isSel = activeBand.filterType == ft
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSel) OrcaChrome.ink
                                    else OrcaChrome.neutral(Color(0xFF22242B), MaterialTheme.orca.bgSurfaceElevated)
                                )
                                .clickable(enabled = peqInteractive) {
                                    onUpdateBand(selectedBandIndex, activeBand.copy(filterTypeCode = ft.code))
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${ft.aboTag} (${ft.name})",
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) OrcaChrome.onPrimaryButton else OrcaChrome.ink
                            )
                        }
                    }
                }

                val logMin = remember { ln(20.0) }
                val logMax = remember { ln(20_000.0) }
                val freqFrac = ((ln(activeBand.freqHz.coerceIn(20f, 20_000f).toDouble()) - logMin) / (logMax - logMin))
                    .toFloat().coerceIn(0f, 1f)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Center Frequency", style = MaterialTheme.typography.bodySmall, color = OrcaChrome.neutral(Color(0xFFD1D5DB), MaterialTheme.orca.textSecondary))
                        Text(
                            if (activeBand.freqHz >= 1000f) "${"%.2f".format(activeBand.freqHz / 1000f)} kHz" else "${activeBand.freqHz.roundToInt()} Hz",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaChrome.ink
                        )
                    }
                    Slider(
                        value = freqFrac,
                        onValueChange = { f ->
                            val hz = kotlin.math.exp(logMin + f * (logMax - logMin)).toFloat().coerceIn(20f, 20_000f)
                            onUpdateBand(selectedBandIndex, activeBand.copy(freqHz = hz))
                        },
                        enabled = peqInteractive,
                        colors = sliderColors()
                    )
                }

                DspDbSliderRow(
                    label = "Gain (Band ${selectedBandIndex + 1})",
                    valueDb = activeBand.gainDb,
                    enabled = peqInteractive,
                    onValueChange = { g ->
                        onUpdateBand(selectedBandIndex, activeBand.copy(gainDb = g))
                    }
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Q-Factor", style = MaterialTheme.typography.bodySmall, color = OrcaChrome.neutral(Color(0xFFD1D5DB), MaterialTheme.orca.textSecondary))
                        Text("${"%.2f".format(activeBand.q)}", style = MaterialTheme.typography.bodySmall, color = OrcaChrome.ink)
                    }
                    Slider(
                        value = activeBand.q,
                        onValueChange = { q ->
                            onUpdateBand(selectedBandIndex, activeBand.copy(q = q.coerceIn(0.2f, 12f)))
                        },
                        valueRange = 0.2f..12f,
                        enabled = peqInteractive,
                        colors = sliderColors()
                    )
                }
            }
        }
    }
}

@Composable
private fun RustAutoEqImportDialog(
    onDismiss: () -> Unit,
    onImport: (String, String) -> Unit,
) {
    var nameText by remember { mutableStateOf("My IEM AutoEQ") }
    var rawText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Equalizer APO / Squig.link .txt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Paste Preamp + Filter lines") },
                    placeholder = { Text("Preamp: -4.2 dB\nFilter 1: ON LSC Fc 35 Hz Gain 2.5 dB Q 0.70") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onImport(nameText, rawText) }) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
