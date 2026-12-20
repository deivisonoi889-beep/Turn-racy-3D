package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CarCategory
import com.example.data.CarCustomization
import com.example.data.ColorOption
import com.example.data.GameCatalog
import com.example.data.PartOption
import com.example.data.PlayerProgress
import com.example.ui.theme.BrakeRed
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitGlass
import com.example.ui.theme.CockpitSurfaceHigh
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.RacingOrange
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrophyGold

@Composable
fun GarageOverlay(
    progress: PlayerProgress,
    previewCarId: String,
    insufficientCoins: Boolean,
    onDragOrbit: (Float, Float) -> Unit,
    onSelectPreviewCar: (String) -> Unit,
    onBuyOrEquip: (String) -> Unit,
    onSelectPaint: (String) -> Unit,
    onUpdateCustomization: (CarCustomization) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = CARROS (24), 1 = TUNING (18 opções)
    var selectedCategory by remember { mutableStateOf(CarCategory.ALL) }

    val car = GameCatalog.carById(previewCarId)
    val isUnlocked = car.id in progress.unlockedCarIds
    val isEquipped = progress.selectedCarId == car.id
    val custom = progress.customization

    val filteredCars = remember(selectedCategory) {
        if (selectedCategory == CarCategory.ALL) GameCatalog.cars
        else GameCatalog.cars.filter { it.category == selectedCategory }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-screen left drag gesture region so user can spin the 3D car in 360°!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragOrbit(-dragAmount.x * 0.008f, dragAmount.y * 0.004f)
                    }
                }
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Left area: floating header & orbit hint over the open 3D car showcase
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = CockpitGlass,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("garage_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = TextPrimary
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "${stringResource(R.string.btn_garage)} (${GameCatalog.cars.size})",
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 20.sp),
                            color = TextPrimary
                        )
                        Text(
                            text = "${car.name} • ${car.category.label}",
                            color = NitroCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        color = CockpitGlass,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, TrophyGold.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.MonetizationOn, contentDescription = null, tint = TrophyGold, modifier = Modifier.size(15.dp))
                            Text(progress.coins.toString(), style = MaterialTheme.typography.titleMedium, color = TrophyGold)
                        }
                    }
                }

                // Bottom hint chip + live stats pill
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = CockpitGlass,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CockpitBorder),
                        modifier = Modifier.width(220.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CarStatBar(stringResource(R.string.label_speed), car.speedRating, RacingOrange)
                            CarStatBar(stringResource(R.string.label_accel), car.accelRating, NitroCyan)
                            CarStatBar(stringResource(R.string.label_handling), car.handlingRating, SignalGreen)
                        }
                    }
                    Surface(
                        color = CockpitGlass,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, CockpitBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.RotateRight, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(15.dp))
                            Text(stringResource(R.string.hint_drag_orbit), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                    }
                    Text(
                        text = stringResource(R.string.credits_3d_models),
                        color = TextSecondary.copy(alpha = 0.72f),
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Right side cockpit panel: Switch between 24 Cars and 18 Customizations
            Surface(
                color = CockpitGlass,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, CockpitBorder),
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Mode Tabs: CARROS / TUNING
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = { selectedTab = 0 },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selectedTab == 0) RacingOrange else CockpitSurfaceHigh,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("garage_tab_cars")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("CARROS (${GameCatalog.cars.size})", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            }
                        }
                        Surface(
                            onClick = { selectedTab = 1 },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selectedTab == 1) NitroCyan else CockpitSurfaceHigh,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("garage_tab_tuning")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    Icons.Default.Build,
                                    contentDescription = null,
                                    tint = if (selectedTab == 1) Color(0xFF06131C) else TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "TUNING (18)",
                                    color = if (selectedTab == 1) Color(0xFF06131C) else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }

                    if (selectedTab == 0) {
                        // Category filter chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CarCategory.entries.forEach { cat ->
                                val active = selectedCategory == cat
                                Surface(
                                    onClick = { selectedCategory = cat },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (active) NitroCyan.copy(alpha = 0.28f) else CockpitSurfaceHigh,
                                    border = BorderStroke(1.dp, if (active) NitroCyan else CockpitBorder)
                                ) {
                                    Text(
                                        text = cat.label,
                                        color = if (active) NitroCyan else TextSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }

                        // Scrollable 24-car catalog
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            filteredCars.forEach { item ->
                                val selected = item.id == previewCarId
                                val owned = item.id in progress.unlockedCarIds
                                Surface(
                                    onClick = { onSelectPreviewCar(item.id) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) RacingOrange.copy(alpha = 0.26f) else CockpitSurfaceHigh,
                                    border = BorderStroke(
                                        if (selected) 1.5.dp else 1.dp,
                                        if (selected) RacingOrange else CockpitBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("garage_car_${item.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                if (!owned) {
                                                    Icon(Icons.Default.Lock, contentDescription = null, tint = TrophyGold, modifier = Modifier.size(13.dp))
                                                }
                                                Text(
                                                    text = item.name,
                                                    color = TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Black,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "${item.category.label} • ${item.tagline}",
                                                color = TextSecondary,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = when {
                                                item.id == progress.selectedCarId -> "USO"
                                                owned -> "SEU"
                                                else -> "${item.price}"
                                            },
                                            color = when {
                                                item.id == progress.selectedCarId -> SignalGreen
                                                owned -> NitroCyan
                                                else -> TrophyGold
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(start = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Scrollable 18 live 3D customization sections!
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // 1. Paint colors
                            CustomSectionLabel("1. PINTURA (${GameCatalog.paints.size})")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GameCatalog.paints.forEach { paint ->
                                    val selected = progress.selectedPaintId == paint.id
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(Color(paint.r, paint.g, paint.b))
                                            .border(
                                                if (selected) 2.5.dp else 1.dp,
                                                if (selected) TextPrimary else Color.White.copy(alpha = 0.25f),
                                                CircleShape
                                            )
                                            .clickable { onSelectPaint(paint.id) }
                                            .testTag("paint_${paint.id}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = paint.name,
                                                tint = if (paint.id == "pearl" || paint.id == "gold") Color.Black else Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // 2. Finish
                            PartChipSection("2. ACABAMENTO", custom.finishId, GameCatalog.finishes.map { PartOption(it.id, it.name) }) {
                                onUpdateCustomization(custom.copy(finishId = it))
                            }
                            // 3. Body Kit
                            PartChipSection("3. BODY KIT", custom.bodyKitId, GameCatalog.bodyKits) {
                                onUpdateCustomization(custom.copy(bodyKitId = it))
                            }
                            // 4. Hood
                            PartChipSection("4. CAPÔ", custom.hoodId, GameCatalog.hoods) {
                                onUpdateCustomization(custom.copy(hoodId = it))
                            }
                            // 5. Roof
                            PartChipSection("5. TETO", custom.roofId, GameCatalog.roofs) {
                                onUpdateCustomization(custom.copy(roofId = it))
                            }
                            // 6. Spoiler
                            PartChipSection("6. AEROFÓLIO", custom.spoilerId, GameCatalog.spoilers) {
                                onUpdateCustomization(custom.copy(spoilerId = it))
                            }
                            // 7. Livery
                            PartChipSection("7. PINTURA DE CORRIDA", custom.liveryId, GameCatalog.liveries) {
                                onUpdateCustomization(custom.copy(liveryId = it))
                            }
                            // 8. Exhaust
                            PartChipSection("8. ESCAPAMENTO", custom.exhaustId, GameCatalog.exhausts) {
                                onUpdateCustomization(custom.copy(exhaustId = it))
                            }
                            // 9. Stance
                            PartChipSection("9. ALTURA / STANCE", custom.stanceId, GameCatalog.stances) {
                                onUpdateCustomization(custom.copy(stanceId = it))
                            }
                            // 10. Camber
                            PartChipSection("10. CAMBAGEM", custom.camberId, GameCatalog.cambers) {
                                onUpdateCustomization(custom.copy(camberId = it))
                            }
                            // 11. Wheel Style
                            PartChipSection("11. MODELO DE RODA", custom.wheelStyleId, GameCatalog.wheelStyles) {
                                onUpdateCustomization(custom.copy(wheelStyleId = it))
                            }
                            // 12. Rim Color
                            ColorChipSection("12. COR DO ARO", custom.rimId, GameCatalog.rims) {
                                onUpdateCustomization(custom.copy(rimId = it))
                            }
                            // 13. Brake Caliper
                            ColorChipSection("13. PINÇA DE FREIO", custom.caliperId, GameCatalog.calipers) {
                                onUpdateCustomization(custom.copy(caliperId = it))
                            }
                            // 14. Window Tint
                            ColorChipSection("14. INSULFILM", custom.tintId, GameCatalog.tints) {
                                onUpdateCustomization(custom.copy(tintId = it))
                            }
                            // 15. Headlights
                            ColorChipSection("15. FARÓIS", custom.headlightId, GameCatalog.headlights) {
                                onUpdateCustomization(custom.copy(headlightId = it))
                            }
                            // 16. Underglow Neon
                            ColorChipSection("16. NEON INFERIOR", custom.underglowId, GameCatalog.underglows) {
                                onUpdateCustomization(custom.copy(underglowId = it))
                            }
                            // 17. Nitro Flame
                            ColorChipSection("17. CHAMA DO NITRO", custom.nitroFlameId, GameCatalog.nitroFlames) {
                                onUpdateCustomization(custom.copy(nitroFlameId = it))
                            }
                            // 18. Drift Smoke
                            ColorChipSection("18. FUMAÇA DE DRIFT", custom.smokeId, GameCatalog.smokeColors) {
                                onUpdateCustomization(custom.copy(smokeId = it))
                            }
                        }
                    }

                    // Bottom Buy / Equip Action
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (insufficientCoins && !isUnlocked) {
                            Text("Moedas insuficientes", style = MaterialTheme.typography.labelSmall, color = BrakeRed)
                        }
                        Button(
                            onClick = { onBuyOrEquip(car.id) },
                            enabled = !isEquipped,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when {
                                    isEquipped -> SignalGreen.copy(alpha = 0.25f)
                                    isUnlocked -> RacingOrange
                                    else -> TrophyGold
                                },
                                contentColor = if (!isUnlocked) Color(0xFF0B0F17) else TextPrimary,
                                disabledContainerColor = SignalGreen.copy(alpha = 0.22f),
                                disabledContentColor = SignalGreen
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("garage_action_button")
                        ) {
                            Text(
                                text = when {
                                    isEquipped -> stringResource(R.string.btn_equipped)
                                    isUnlocked -> stringResource(R.string.btn_equip)
                                    else -> "${stringResource(R.string.btn_buy)} • ${car.price}"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomSectionLabel(title: String) {
    Text(
        text = title,
        color = TextSecondary,
        fontSize = 10.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun PartChipSection(
    title: String,
    selectedId: String,
    options: List<PartOption>,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CustomSectionLabel(title)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { opt ->
                val active = opt.id == selectedId
                Surface(
                    onClick = { onSelect(opt.id) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) RacingOrange.copy(alpha = 0.28f) else CockpitSurfaceHigh,
                    border = BorderStroke(1.dp, if (active) RacingOrange else CockpitBorder)
                ) {
                    Text(
                        text = opt.name,
                        color = if (active) TextPrimary else TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorChipSection(
    title: String,
    selectedId: String,
    options: List<ColorOption>,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CustomSectionLabel(title)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { opt ->
                val active = opt.id == selectedId
                Surface(
                    onClick = { onSelect(opt.id) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) NitroCyan.copy(alpha = 0.22f) else CockpitSurfaceHigh,
                    border = BorderStroke(1.dp, if (active) NitroCyan else CockpitBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    if (opt.id == "none") Color.DarkGray
                                    else Color(opt.r, opt.g, opt.b)
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        )
                        Text(
                            text = opt.name,
                            color = if (active) TextPrimary else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CarStatBar(label: String, value: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextSecondary)
            Text(text = "${(value * 100).toInt()}", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = color)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF232D42))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0.05f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}
