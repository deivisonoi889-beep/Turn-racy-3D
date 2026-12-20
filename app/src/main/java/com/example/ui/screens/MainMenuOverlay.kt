package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ControlMode
import com.example.data.GameCatalog
import com.example.data.GameServerRegion
import com.example.data.OnlinePresenceStats
import com.example.data.PlayerProgress
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitGlass
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.RacingOrange
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrophyGold

@Composable
fun MainMenuOverlay(
    progress: PlayerProgress,
    presenceStats: OnlinePresenceStats,
    appearOffline: Boolean,
    selectedRegion: GameServerRegion,
    isCloudSynced: Boolean,
    syncError: String?,
    onDismissError: () -> Unit,
    onCareerClick: () -> Unit,
    onStoryClick: () -> Unit,
    onFreeRoamClick: () -> Unit,
    onPlayClick: () -> Unit,
    onOnlineClick: () -> Unit,
    onToggleAppearOffline: () -> Unit,
    onGarageClick: () -> Unit,
    onTracksClick: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleControls: () -> Unit,
    onSignOutClick: () -> Unit
) {
    val activeTrack = GameCatalog.trackById(progress.selectedTrackId)
    val activeCar = GameCatalog.carById(progress.selectedCarId)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    0f to Color(0xCC080C14),
                    0.50f to Color(0x66080C14),
                    1f to Color.Transparent
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        // Top-right presence, currency, cloud badge, & quick settings
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Presence status chip (shows OFFLINE when invisible mode is active) -> opens Online Lobby
            Surface(
                onClick = onOnlineClick,
                color = CockpitGlass,
                shape = RoundedCornerShape(50),
                border = BorderStroke(
                    1.dp,
                    if (appearOffline) CockpitBorder else SignalGreen.copy(alpha = 0.55f)
                ),
                modifier = Modifier.testTag("menu_presence_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (appearOffline) TextSecondary else SignalGreen)
                    )
                    Icon(
                        imageVector = if (appearOffline) Icons.Default.VisibilityOff else Icons.Default.Groups,
                        contentDescription = null,
                        tint = if (appearOffline) TextSecondary else SignalGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (appearOffline) {
                            stringResource(R.string.label_status_offline)
                        } else {
                            "${selectedRegion.flag} ${presenceStats.totalOnline}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                        color = if (appearOffline) TextSecondary else TextPrimary
                    )
                }
            }

            // One-tap toggle to appear Offline (solo) or Online
            Surface(
                color = CockpitGlass,
                shape = CircleShape,
                border = BorderStroke(
                    1.dp,
                    if (appearOffline) CockpitBorder else SignalGreen.copy(alpha = 0.55f)
                )
            ) {
                IconButton(
                    onClick = onToggleAppearOffline,
                    modifier = Modifier.testTag("toggle_menu_offline_button")
                ) {
                    Icon(
                        imageVector = if (appearOffline) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = stringResource(R.string.cd_toggle_appear_offline),
                        tint = if (appearOffline) TextSecondary else SignalGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (isCloudSynced) {
                Surface(
                    color = CockpitGlass,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, NitroCyan.copy(alpha = 0.45f))
                ) {
                    Box(modifier = Modifier.padding(9.dp)) {
                        Icon(
                            imageVector = Icons.Default.CloudDone,
                            contentDescription = stringResource(R.string.label_cloud_synced),
                            tint = NitroCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Surface(
                color = CockpitGlass,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, TrophyGold.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MonetizationOn,
                        contentDescription = null,
                        tint = TrophyGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = progress.coins.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = TrophyGold
                    )
                }
            }

            Surface(
                onClick = onToggleControls,
                color = CockpitGlass,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, CockpitBorder),
                modifier = Modifier.testTag("toggle_controls_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (progress.controlMode == ControlMode.TILT) {
                            Icons.Default.ScreenRotation
                        } else {
                            Icons.Default.SportsEsports
                        },
                        contentDescription = stringResource(R.string.cd_controls),
                        tint = NitroCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (progress.controlMode == ControlMode.TILT) {
                            stringResource(R.string.controls_tilt)
                        } else {
                            stringResource(R.string.controls_buttons)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                }
            }

            Surface(
                color = CockpitGlass,
                shape = CircleShape,
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                IconButton(
                    onClick = onToggleSound,
                    modifier = Modifier.testTag("toggle_sound_button")
                ) {
                    Icon(
                        imageVector = if (progress.soundEnabled) {
                            Icons.AutoMirrored.Filled.VolumeUp
                        } else {
                            Icons.AutoMirrored.Filled.VolumeOff
                        },
                        contentDescription = stringResource(R.string.cd_sound),
                        tint = if (progress.soundEnabled) TextPrimary else TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                color = CockpitGlass,
                shape = CircleShape,
                border = BorderStroke(1.dp, CockpitBorder)
            ) {
                IconButton(
                    onClick = onSignOutClick,
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = stringResource(R.string.cd_sign_out),
                        tint = TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        if (syncError != null) {
            Surface(
                color = Color(0xCC2A1010),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xAAFF5252)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth(0.46f)
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFFF7A7A), modifier = Modifier.size(18.dp))
                    Text(syncError, style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismissError) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_dismiss_error), tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Left hero title & action deck leaving live 3D car visible on the right!
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.49f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                color = RacingOrange.copy(alpha = 0.2f),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, RacingOrange.copy(alpha = 0.65f))
            ) {
                Text(
                    text = stringResource(R.string.tagline),
                    style = MaterialTheme.typography.labelSmall,
                    color = RacingOrange,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "APEX 3D",
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 42.sp),
                color = TextPrimary
            )

            Text(
                text = "${activeTrack.name} • ${activeCar.name}",
                style = MaterialTheme.typography.bodyMedium,
                color = NitroCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Primary row: CARREIRA + ONLINE 1v1
            Row(
                modifier = Modifier.fillMaxWidth(0.95f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCareerClick,
                    colors = ButtonDefaults.buttonColors(containerColor = RacingOrange, contentColor = TextPrimary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .height(50.dp)
                        .testTag("career_button")
                ) {
                    Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.btn_career),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Black)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.Star, contentDescription = null, tint = TrophyGold, modifier = Modifier.size(13.dp))
                    Text(
                        text = "${progress.totalCareerStars}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TrophyGold
                    )
                }

                Button(
                    onClick = onOnlineClick,
                    colors = ButtonDefaults.buttonColors(containerColor = SignalGreen, contentColor = Color(0xFF04140D)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(50.dp)
                        .testTag("online_button")
                ) {
                    Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.btn_online),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Black)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Second row: MODO HISTÓRIA + MODO LIVRE (unlocked after story complete)
            Row(
                modifier = Modifier.fillMaxWidth(0.95f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onStoryClick,
                    color = CockpitGlass,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, TrophyGold.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("story_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = TrophyGold, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "${stringResource(R.string.btn_story)} ${progress.completedStoryChapters}/${GameCatalog.storyChapters.size}",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                            color = TrophyGold,
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    onClick = { if (progress.isFreeRoamUnlocked) onFreeRoamClick() else onStoryClick() },
                    color = CockpitGlass,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (progress.isFreeRoamUnlocked) NitroCyan else CockpitBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("free_roam_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (progress.isFreeRoamUnlocked) Icons.Default.Explore else Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (progress.isFreeRoamUnlocked) NitroCyan else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.btn_free_roam),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                            color = if (progress.isFreeRoamUnlocked) TextPrimary else TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            if (!progress.isFreeRoamUnlocked) {
                Text(
                    text = stringResource(R.string.label_free_roam_locked),
                    color = TextSecondary.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 3.dp, start = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Third row: CORRER + GARAGEM + PISTAS
            Row(
                modifier = Modifier.fillMaxWidth(0.95f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onPlayClick,
                    color = CockpitGlass,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, NitroCyan.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("play_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.btn_quick_race), style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp), color = TextPrimary)
                    }
                }

                Surface(
                    onClick = onGarageClick,
                    color = CockpitGlass,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("garage_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.btn_garage), style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp), color = TextPrimary)
                    }
                }

                Surface(
                    onClick = onTracksClick,
                    color = CockpitGlass,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CockpitBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tracks_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Map, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.btn_tracks), style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp), color = TextPrimary)
                    }
                }
            }
        }
    }
}
