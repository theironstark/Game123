package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ads.AdMobManager
import com.example.audio.SoundEffectPlayer
import com.example.ui.theme.AppBackground
import com.example.ui.theme.BoardCardBorder
import com.example.ui.theme.CollisionRed
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.HeartEmptyGray
import com.example.ui.theme.HeartRed
import com.example.ui.theme.HintGold
import com.example.ui.theme.NavyArrowPrimary
import com.example.ui.theme.SkyBlueArrow
import com.example.ui.theme.SurfacePillGray
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDarkNavy
import com.example.ui.theme.TextSlateGray
import com.example.viewmodel.PuzzleUiState
import com.example.viewmodel.PuzzleViewModel
import kotlin.math.roundToInt

/**
 * Ultra-clean instant-play puzzle screen.
 * Opens directly into the player's last unlocked stage with minimal HUD, impact-only camera shake,
 * SoundPool audio effects, rewarded video triggers, explicit Reset progress button,
 * and a fixed 320x50 bottom banner slot.
 */
@Composable
fun PuzzleScreen(
    viewModel: PuzzleViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val adState by AdMobManager.adState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    // Sharp impact camera shake triggered strictly on blocked collision / wrong move (ZERO shake on clean escape)
    val shakeOffsetX = remember { Animatable(0f) }
    val shakeOffsetY = remember { Animatable(0f) }

    LaunchedEffect(uiState.collisionShakeTick) {
        if (uiState.collisionShakeTick > 0) {
            val impulseX = listOf(-20f, 18f, -14f, 10f, -5f, 0f)
            val impulseY = listOf(8f, -7f, 5f, -3f, 2f, 0f)
            for (i in impulseX.indices) {
                shakeOffsetX.animateTo(impulseX[i], animationSpec = tween(durationMillis = 34))
                shakeOffsetY.snapTo(impulseY[i])
            }
            shakeOffsetX.snapTo(0f)
            shakeOffsetY.snapTo(0f)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("puzzle_main_screen"),
            color = AppBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Main gameplay column (takes all space above the fixed 320x50 banner)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // 1. Minimal Top HUD: Mute/Unmute | Stage + 3 Hearts | Restart
                    MinimalTopHud(
                        uiState = uiState,
                        onToggleMute = viewModel::toggleMute,
                        onRestart = viewModel::restartCurrentStage
                    )

                    // 2. Active Puzzle Board (impact shake applies strictly on collision)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = true)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BoardCanvas(
                            rows = uiState.rows,
                            cols = uiState.cols,
                            nodes = uiState.nodes,
                            arrows = uiState.arrows,
                            highlightedRayNodes = uiState.highlightedRayNodes,
                            isHighlightedRayBlocked = uiState.isHighlightedRayBlocked,
                            collisionFlashActive = uiState.collisionFlashActive,
                            escapeBurstEvent = uiState.escapeBurstEvent,
                            lastTapCell = uiState.lastTapCell,
                            onCellTapped = viewModel::onCellTapped,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .offset {
                                    IntOffset(
                                        x = shakeOffsetX.value.roundToInt(),
                                        y = shakeOffsetY.value.roundToInt()
                                    )
                                }
                                .shadow(
                                    elevation = 8.dp,
                                    shape = RoundedCornerShape(24.dp),
                                    spotColor = NavyArrowPrimary.copy(alpha = 0.12f)
                                )
                        )

                        // Simple Revive / Continue Prompt on Fail
                        androidx.compose.animation.AnimatedVisibility(
                            visible = uiState.isOutOfHearts && !uiState.isStageCleared,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            ReviveOverlayCard(
                                onContinueRevive = {
                                    SoundEffectPlayer.unlockOnTouch()
                                    SoundEffectPlayer.playTap()
                                    AdMobManager.showRewardedAd(
                                        context = context,
                                        rewardTitle = "Hearts Refilled",
                                        onRewardEarned = viewModel::reviveWithFullHearts
                                    )
                                },
                                onRestart = viewModel::restartCurrentStage
                            )
                        }

                        // Clean Stage Clear Prompt triggering Rewarded Video Ad before Next Stage
                        androidx.compose.animation.AnimatedVisibility(
                            visible = uiState.isStageCleared,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            StageClearOverlayCard(
                                stageNumber = uiState.stageNumber,
                                onNextStage = {
                                    SoundEffectPlayer.unlockOnTouch()
                                    SoundEffectPlayer.playTap()
                                    AdMobManager.showRewardedAd(
                                        context = context,
                                        rewardTitle = "Stage ${uiState.stageNumber + 1}",
                                        onRewardEarned = viewModel::advanceToNextStage
                                    )
                                }
                            )
                        }
                    }

                    // 3. Clean Extra Heart, Hint, and Reset Progress Controls
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        BottomPowerUpRow(
                            heartsRemaining = uiState.heartsRemaining,
                            maxHearts = uiState.maxHearts,
                            hintsRemaining = uiState.hintsRemaining,
                            isPlayable = !uiState.isStageCleared && !uiState.isOutOfHearts,
                            onExtraHeart = {
                                SoundEffectPlayer.unlockOnTouch()
                                SoundEffectPlayer.playTap()
                                AdMobManager.showRewardedAd(
                                    context = context,
                                    rewardTitle = "+1 Heart",
                                    onRewardEarned = viewModel::grantExtraHeart
                                )
                            },
                            onHint = {
                                SoundEffectPlayer.unlockOnTouch()
                                if (uiState.hintsRemaining > 0) {
                                    viewModel.useSavedHint()
                                } else {
                                    SoundEffectPlayer.playTap()
                                    AdMobManager.showRewardedAd(
                                        context = context,
                                        rewardTitle = "Hint Unlocked",
                                        onRewardEarned = { viewModel.grantRewardedHintsAndReveal(3) }
                                    )
                                }
                            }
                        )

                        TextButton(
                            onClick = {
                                SoundEffectPlayer.unlockOnTouch()
                                SoundEffectPlayer.playTap()
                                showResetConfirmDialog = true
                            },
                            modifier = Modifier.testTag("button_reset_progress")
                        ) {
                            Text(
                                text = stringResource(R.string.action_reset_progress),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSlateGray
                            )
                        }
                    }
                }

                // 4. Fixed 320x50 Bottom Banner Ad Container (non-overlapping, zero debug text)
                BottomBannerAdSlot(adState = adState)
            }
        }

        // Confirmation dialog before wiping saved player progress
        if (showResetConfirmDialog) {
            AlertDialog(
                onDismissRequest = {
                    SoundEffectPlayer.playTap()
                    showResetConfirmDialog = false
                },
                title = {
                    Text(
                        text = stringResource(R.string.reset_progress_title),
                        color = TextDarkNavy,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.reset_progress_message),
                        color = TextSlateGray
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showResetConfirmDialog = false
                            viewModel.resetProgress()
                        },
                        modifier = Modifier.testTag("button_confirm_reset_progress")
                    ) {
                        Text(
                            text = stringResource(R.string.action_confirm_reset),
                            color = CollisionRed,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            SoundEffectPlayer.playTap()
                            showResetConfirmDialog = false
                        },
                        modifier = Modifier.testTag("button_cancel_reset_progress")
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            color = TextDarkNavy
                        )
                    }
                },
                containerColor = SurfaceWhite
            )
        }

        // Preview-safe Rewarded Video Overlay
        val activeSession = adState.activeAdSession
        if (activeSession != null) {
            RewardedAdOverlay(
                session = activeSession,
                onCompleted = AdMobManager::completeActiveAdSession
            )
        }
    }
}

@Composable
private fun MinimalTopHud(
    uiState: PuzzleUiState,
    onToggleMute: () -> Unit,
    onRestart: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Mute / Unmute Sound Icon
        IconButton(
            onClick = onToggleMute,
            modifier = Modifier
                .size(48.dp)
                .background(SurfaceWhite, CircleShape)
                .border(1.dp, BoardCardBorder, CircleShape)
                .testTag("button_mute_toggle")
        ) {
            Icon(
                imageVector = if (uiState.isMuted) {
                    Icons.AutoMirrored.Filled.VolumeOff
                } else {
                    Icons.AutoMirrored.Filled.VolumeUp
                },
                contentDescription = stringResource(
                    if (uiState.isMuted) R.string.cd_unmute else R.string.cd_mute
                ),
                tint = if (uiState.isMuted) TextSlateGray else NavyArrowPrimary,
                modifier = Modifier.size(22.dp)
            )
        }

        // Center: Stage Number + 3 Hearts
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.testTag("stage_hud_header")
        ) {
            Text(
                text = stringResource(R.string.stage_label, uiState.stageNumber),
                style = MaterialTheme.typography.titleLarge,
                color = TextDarkNavy,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("hearts_row")
            ) {
                for (heartIndex in 1..uiState.maxHearts) {
                    val isAlive = heartIndex <= uiState.heartsRemaining
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = stringResource(
                            if (isAlive) R.string.cd_heart_full else R.string.cd_heart_empty
                        ),
                        tint = if (isAlive) HeartRed else HeartEmptyGray,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Restart Stage Icon
        IconButton(
            onClick = onRestart,
            modifier = Modifier
                .size(48.dp)
                .background(SurfaceWhite, CircleShape)
                .border(1.dp, BoardCardBorder, CircleShape)
                .testTag("button_restart_stage")
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = stringResource(R.string.cd_restart),
                tint = NavyArrowPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun BottomPowerUpRow(
    heartsRemaining: Int,
    maxHearts: Int,
    hintsRemaining: Int,
    isPlayable: Boolean,
    onExtraHeart: () -> Unit,
    onHint: () -> Unit
) {
    val canAddHeart = isPlayable && heartsRemaining < maxHearts

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Extra Heart Trigger (Rewarded Video)
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                onClick = onExtraHeart,
                enabled = canAddHeart,
                shape = RoundedCornerShape(50),
                color = if (canAddHeart) SurfaceWhite else SurfacePillGray,
                shadowElevation = if (canAddHeart) 3.dp else 0.dp,
                modifier = Modifier
                    .height(48.dp)
                    .border(
                        width = 1.dp,
                        color = if (canAddHeart) HeartRed.copy(alpha = 0.45f) else BoardCardBorder,
                        shape = RoundedCornerShape(50)
                    )
                    .testTag("button_extra_heart")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = stringResource(R.string.cd_extra_heart),
                        tint = if (canAddHeart) HeartRed else HeartEmptyGray,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.action_extra_heart),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canAddHeart) TextDarkNavy else TextSlateGray,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (canAddHeart) {
                RewardVideoBadge(
                    modifier = Modifier.offset(x = 2.dp, y = (-4).dp)
                )
            }
        }

        Spacer(modifier = Modifier.size(16.dp))

        // Hint Trigger (Uses saved hint if available; Rewarded Video when 0)
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                onClick = onHint,
                enabled = isPlayable,
                shape = RoundedCornerShape(50),
                color = if (isPlayable) SurfaceWhite else SurfacePillGray,
                shadowElevation = if (isPlayable) 3.dp else 0.dp,
                modifier = Modifier
                    .height(48.dp)
                    .border(
                        width = 1.dp,
                        color = if (isPlayable) SkyBlueArrow.copy(alpha = 0.5f) else BoardCardBorder,
                        shape = RoundedCornerShape(50)
                    )
                    .testTag("button_hint")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lightbulb,
                        contentDescription = stringResource(R.string.cd_hint),
                        tint = if (isPlayable) HintGold else TextSlateGray,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (hintsRemaining > 0) {
                            stringResource(R.string.action_hint_count, hintsRemaining)
                        } else {
                            stringResource(R.string.action_hint)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isPlayable) TextDarkNavy else TextSlateGray,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (isPlayable && hintsRemaining == 0) {
                RewardVideoBadge(
                    modifier = Modifier.offset(x = 2.dp, y = (-4).dp)
                )
            }
        }
    }
}

@Composable
private fun ReviveOverlayCard(
    onContinueRevive: () -> Unit,
    onRestart: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth(0.88f)
            .shadow(12.dp, RoundedCornerShape(24.dp))
            .background(SurfaceWhite, RoundedCornerShape(24.dp))
            .border(1.5.dp, HeartRed.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(24.dp)
            .testTag("revive_overlay_card"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Favorite,
            contentDescription = null,
            tint = HeartRed,
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.stage_failed_title),
            style = MaterialTheme.typography.headlineMedium,
            color = TextDarkNavy,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.stage_failed_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSlateGray,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onContinueRevive,
            colors = ButtonDefaults.buttonColors(
                containerColor = SkyBlueArrow,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("button_continue_revive")
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = stringResource(R.string.action_continue),
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onRestart,
            colors = ButtonDefaults.buttonColors(
                containerColor = SurfacePillGray,
                contentColor = TextDarkNavy
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("button_revive_restart")
        ) {
            Text(
                text = stringResource(R.string.action_restart),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun StageClearOverlayCard(
    stageNumber: Int,
    onNextStage: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth(0.86f)
            .shadow(14.dp, RoundedCornerShape(24.dp))
            .background(SurfaceWhite, RoundedCornerShape(24.dp))
            .border(1.5.dp, SkyBlueArrow, RoundedCornerShape(24.dp))
            .padding(24.dp)
            .testTag("stage_clear_overlay_card"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = EmeraldSuccess,
            modifier = Modifier.size(46.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.stage_cleared_title),
            style = MaterialTheme.typography.headlineMedium,
            color = TextDarkNavy,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.stage_label, stageNumber),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSlateGray
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onNextStage,
            colors = ButtonDefaults.buttonColors(
                containerColor = SkyBlueArrow,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("button_next_stage")
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = stringResource(R.string.action_next_stage),
                fontWeight = FontWeight.Bold
            )
        }
    }
}
