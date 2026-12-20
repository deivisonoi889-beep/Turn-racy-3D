package com.example.ui

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.SoundEngine
import com.example.data.CarCustomization
import com.example.data.ControlMode
import com.example.data.GameCatalog
import com.example.data.GameScreen
import com.example.data.GameServerRegion
import com.example.data.HudSnapshot
import com.example.data.OnlinePresenceStats
import com.example.data.OnlineRoomData
import com.example.data.PlayerProgress
import com.example.data.RacePhase
import com.example.data.RaceResult
import com.example.data.StoryChapter
import com.example.data.StoryChoiceOption
import com.example.data.remote.FirestoreGameRepository
import com.example.data.remote.OnlineMultiplayerRepository
import com.example.engine3d.MinimapPoint
import com.example.engine3d.RaceEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameViewModel(
    application: Application,
    firestore: FirebaseFirestore,
    val userId: String,
    val displayName: String = Firebase.auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Piloto"
) : AndroidViewModel(application) {
    private val repository = FirestoreGameRepository(firestore, userId)
    private val onlineRepo = OnlineMultiplayerRepository(firestore, userId, displayName)
    val soundEngine = SoundEngine()

    val raceEngine = RaceEngine(
        soundEngine = soundEngine,
        onRaceFinished = { rawResult ->
            handleRaceFinished(rawResult)
        }
    )

    private val _screen = MutableStateFlow(GameScreen.MENU)
    val screen: StateFlow<GameScreen> = _screen.asStateFlow()

    private val _progress = MutableStateFlow(PlayerProgress())
    val progress: StateFlow<PlayerProgress> = _progress.asStateFlow()

    private val _hud = MutableStateFlow(HudSnapshot())
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    private val _minimapTrack = MutableStateFlow(raceEngine.world.minimapPoints)
    val minimapTrack: StateFlow<List<MinimapPoint>> = _minimapTrack.asStateFlow()

    private val _raceResult = MutableStateFlow<RaceResult?>(null)
    val raceResult: StateFlow<RaceResult?> = _raceResult.asStateFlow()

    private val _garagePreviewCarId = MutableStateFlow(GameCatalog.cars.first().id)
    val garagePreviewCarId: StateFlow<String> = _garagePreviewCarId.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _insufficientCoinsFlag = MutableStateFlow(false)
    val insufficientCoinsFlag: StateFlow<Boolean> = _insufficientCoinsFlag.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private val _isCloudSynced = MutableStateFlow(false)
    val isCloudSynced: StateFlow<Boolean> = _isCloudSynced.asStateFlow()

    private val prefs = application.getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)

    // Online state (defaults to appear-offline so the player can play solo privately)
    private val _appearOffline = MutableStateFlow(prefs.getBoolean(KEY_APPEAR_OFFLINE, true))
    val appearOffline: StateFlow<Boolean> = _appearOffline.asStateFlow()

    private val _presenceStats = MutableStateFlow(OnlinePresenceStats())
    val presenceStats: StateFlow<OnlinePresenceStats> = _presenceStats.asStateFlow()

    private val _selectedRegion = MutableStateFlow(GameServerRegion.BR)
    val selectedRegion: StateFlow<GameServerRegion> = _selectedRegion.asStateFlow()

    private val _activeRoom = MutableStateFlow<OnlineRoomData?>(null)
    val activeRoom: StateFlow<OnlineRoomData?> = _activeRoom.asStateFlow()

    private val _onlineError = MutableStateFlow<String?>(null)
    val onlineError: StateFlow<String?> = _onlineError.asStateFlow()

    private val _onlineBusy = MutableStateFlow(false)
    val onlineBusy: StateFlow<Boolean> = _onlineBusy.asStateFlow()

    private var roomObserverJob: Job? = null
    private var telemetryLoopJob: Job? = null
    private var onlineRaceStartedForRoom: String? = null

    init {
        viewModelScope.launch {
            val initResult = repository.ensureProfileExists()
            if (initResult.isFailure) {
                _syncError.value = "Não foi possível conectar ao salvamento na nuvem."
            }
        }
        viewModelScope.launch {
            repository.observeProgress { msg ->
                _syncError.value = msg
            }.collect { p ->
                _progress.value = p
                _isCloudSynced.value = true
                soundEngine.enabled = p.soundEnabled
                raceEngine.input.useTilt = (p.controlMode == ControlMode.TILT)
                val carIdToShow = if (_screen.value == GameScreen.GARAGE) _garagePreviewCarId.value else p.selectedCarId
                applyEngineConfig(p.selectedTrackId, carIdToShow, p.selectedPaintId, p.customization)
            }
        }
        // Observe real online players across servers
        viewModelScope.launch {
            onlineRepo.observeOnlinePresence { msg ->
                _onlineError.value = msg
            }.collect { stats ->
                _presenceStats.value = stats
            }
        }
        // Heartbeat presence every 20 seconds (skipped while appear-offline is enabled)
        viewModelScope.launch {
            if (_appearOffline.value) {
                onlineRepo.setPresenceOffline()
            }
            while (isActive) {
                if (!_appearOffline.value) {
                    onlineRepo.setPresenceOnline(_selectedRegion.value.code)
                }
                delay(20_000L)
            }
        }
    }

    fun clearSyncError() {
        _syncError.value = null
    }

    fun clearOnlineError() {
        _onlineError.value = null
    }

    fun signOut(context: Context) {
        clearInputs()
        stopTelemetryLoop()
        roomObserverJob?.cancel()
        soundEngine.release()
        viewModelScope.launch {
            withContext(NonCancellable) {
                onlineRepo.setPresenceOffline()
                try {
                    CredentialManager.create(context.applicationContext)
                        .clearCredentialState(ClearCredentialStateRequest())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Auth", "Failed to clear credential state on sign-out", e)
                }
                Firebase.auth.signOut()
            }
        }
    }

    fun onHudSnapshot(snapshot: HudSnapshot) {
        _hud.value = snapshot
    }

    private fun applyEngineConfig(
        trackId: String,
        carId: String,
        paintId: String,
        customization: CarCustomization = _progress.value.customization
    ) {
        val track = GameCatalog.trackById(trackId)
        val car = GameCatalog.carById(carId)
        val paint = GameCatalog.paintById(paintId)
        val prevTrackId = raceEngine.trackSpec.id
        raceEngine.configureSelection(track, car, paint, customization)
        if (prevTrackId != track.id) {
            _minimapTrack.value = raceEngine.world.minimapPoints
        }
    }

    fun openMenu() {
        _isPaused.value = false
        _raceResult.value = null
        stopTelemetryLoop()
        onlineRaceStartedForRoom = null
        _screen.value = GameScreen.MENU
        val p = _progress.value
        applyEngineConfig(p.selectedTrackId, p.selectedCarId, p.selectedPaintId, p.customization)
        raceEngine.setMode(RacePhase.MENU_ORBIT)
    }

    fun openTracks() {
        _isPaused.value = false
        _screen.value = GameScreen.TRACKS
        raceEngine.setMode(RacePhase.MENU_ORBIT)
    }

    fun openCareer() {
        _isPaused.value = false
        _raceResult.value = null
        _screen.value = GameScreen.CAREER
        raceEngine.setMode(RacePhase.MENU_ORBIT)
    }

    fun openStory() {
        _isPaused.value = false
        _raceResult.value = null
        _screen.value = GameScreen.STORY
        raceEngine.setMode(RacePhase.MENU_ORBIT)
    }

    fun openOnlineLobby() {
        _isPaused.value = false
        _raceResult.value = null
        _onlineError.value = null
        _screen.value = GameScreen.ONLINE_LOBBY
        raceEngine.setMode(RacePhase.MENU_ORBIT)
    }

    fun openFreeRoam() {
        val p = _progress.value
        if (!p.isFreeRoamUnlocked) {
            openStory()
            return
        }
        _isPaused.value = false
        _raceResult.value = null
        clearInputs()
        applyEngineConfig(p.selectedTrackId, p.selectedCarId, p.selectedPaintId, p.customization)
        _screen.value = GameScreen.FREE_ROAM
        raceEngine.startFreeRoamCity()
    }

    fun cycleFreeRoamCamera() {
        raceEngine.cycleFreeRoamCamera()
    }

    fun resetFreeRoamCar() {
        raceEngine.resetFreeRoamCar()
    }

    fun openGarage() {
        _isPaused.value = false
        _insufficientCoinsFlag.value = false
        _garagePreviewCarId.value = _progress.value.selectedCarId
        _screen.value = GameScreen.GARAGE
        val p = _progress.value
        applyEngineConfig(p.selectedTrackId, p.selectedCarId, p.selectedPaintId, p.customization)
        raceEngine.setMode(RacePhase.GARAGE_ORBIT)
    }

    fun previewGarageCar(carId: String) {
        _insufficientCoinsFlag.value = false
        _garagePreviewCarId.value = carId
        val p = _progress.value
        applyEngineConfig(p.selectedTrackId, carId, p.selectedPaintId, p.customization)
    }

    fun buyOrEquipCar(carId: String) {
        val car = GameCatalog.carById(carId)
        val p = _progress.value
        if (carId in p.unlockedCarIds) {
            viewModelScope.launch {
                val res = repository.selectCar(carId)
                if (res.isFailure) _syncError.value = "Erro ao salvar carro selecionado."
            }
        } else {
            viewModelScope.launch {
                val res = repository.buyAndEquipCar(carId, car.price)
                res.onSuccess { ok ->
                    if (!ok) _insufficientCoinsFlag.value = true
                }.onFailure {
                    _syncError.value = "Erro ao comprar carro na nuvem."
                }
            }
        }
    }

    fun selectPaint(paintId: String) {
        val p = _progress.value
        val carId = if (_screen.value == GameScreen.GARAGE) _garagePreviewCarId.value else p.selectedCarId
        applyEngineConfig(p.selectedTrackId, carId, paintId, p.customization)
        viewModelScope.launch {
            val res = repository.selectPaint(paintId)
            if (res.isFailure) _syncError.value = "Erro ao salvar pintura na nuvem."
        }
    }

    fun updateCustomization(custom: CarCustomization) {
        _progress.value = _progress.value.copy(customization = custom)
        raceEngine.updateCustomization(custom)
        viewModelScope.launch {
            val res = repository.updateCustomization(custom)
            if (res.isFailure) _syncError.value = "Erro ao salvar customização na nuvem."
        }
    }

    fun selectAndStartTrack(trackId: String) {
        val track = GameCatalog.trackById(trackId)
        if (track.onlineOnly) {
            openOnlineLobby()
            return
        }
        if (track.storyOnly && !_progress.value.isStoryComplete) {
            openStory()
            return
        }
        val p = _progress.value
        viewModelScope.launch {
            val res = repository.selectTrack(trackId)
            if (res.isFailure) _syncError.value = "Erro ao salvar pista selecionada."
        }
        applyEngineConfig(trackId, p.selectedCarId, p.selectedPaintId, p.customization)
        startRace()
    }

    fun selectTrackOnly(trackId: String) {
        val p = _progress.value
        viewModelScope.launch {
            val res = repository.selectTrack(trackId)
            if (res.isFailure) _syncError.value = "Erro ao salvar pista selecionada."
        }
        applyEngineConfig(trackId, p.selectedCarId, p.selectedPaintId, p.customization)
    }

    fun startRace() {
        val p = _progress.value
        val track = GameCatalog.trackById(p.selectedTrackId)
        val safeTrackId = if (track.onlineOnly || (track.storyOnly && !p.isStoryComplete)) "costa_solar" else track.id
        applyEngineConfig(safeTrackId, p.selectedCarId, p.selectedPaintId, p.customization)
        _isPaused.value = false
        _raceResult.value = null
        clearInputs()
        _screen.value = GameScreen.RACING
        raceEngine.startRace()
    }

    fun startCareerStage(stageId: String) {
        val stage = GameCatalog.careerStageById(stageId) ?: return
        val p = _progress.value
        if (!p.isStageUnlocked(stage)) return
        viewModelScope.launch {
            val res = repository.selectTrack(stage.trackId)
            if (res.isFailure) _syncError.value = "Erro ao salvar etapa selecionada."
        }
        applyEngineConfig(stage.trackId, p.selectedCarId, p.selectedPaintId, p.customization)
        _isPaused.value = false
        _raceResult.value = null
        clearInputs()
        _screen.value = GameScreen.RACING
        raceEngine.startCareerStage(stage)
    }

    fun startStoryChapter(chapter: StoryChapter, choice: StoryChoiceOption?) {
        val p = _progress.value
        if (!p.isStoryChapterUnlocked(chapter)) return
        if (choice != null) {
            viewModelScope.launch {
                repository.saveStoryChoice(chapter.id, choice.id)
            }
        }
        applyEngineConfig(chapter.trackId, p.selectedCarId, p.selectedPaintId, p.customization)
        _isPaused.value = false
        _raceResult.value = null
        clearInputs()
        _screen.value = GameScreen.RACING
        raceEngine.startStoryChapter(chapter, choice)
    }

    fun startNextStoryChapter(afterChapterId: String) {
        val next = GameCatalog.nextStoryChapter(afterChapterId)
        if (next != null) {
            startStoryChapter(next, next.choices.firstOrNull())
        } else {
            openStory()
        }
    }

    // --- ONLINE MULTIPLAYER ---

    fun toggleAppearOffline() {
        val next = !_appearOffline.value
        _appearOffline.value = next
        prefs.edit().putBoolean(KEY_APPEAR_OFFLINE, next).apply()
        viewModelScope.launch {
            if (next) {
                onlineRepo.setPresenceOffline()
            } else {
                onlineRepo.setPresenceOnline(_selectedRegion.value.code)
            }
        }
    }

    fun selectServerRegion(region: GameServerRegion) {
        _selectedRegion.value = region
        if (!_appearOffline.value) {
            viewModelScope.launch {
                onlineRepo.setPresenceOnline(region.code)
            }
        }
    }

    fun createOnlineRoom(trackId: String, laps: Int) {
        val p = _progress.value
        _onlineBusy.value = true
        _onlineError.value = null
        viewModelScope.launch {
            val res = onlineRepo.createRoom(
                regionCode = _selectedRegion.value.code,
                trackId = trackId,
                laps = laps,
                carId = p.selectedCarId,
                paintId = p.selectedPaintId
            )
            _onlineBusy.value = false
            res.onSuccess { code ->
                observeRoom(code)
            }.onFailure { err ->
                _onlineError.value = err.message ?: "Falha ao criar sala."
            }
        }
    }

    fun joinOnlineRoom(roomCode: String) {
        val p = _progress.value
        _onlineBusy.value = true
        _onlineError.value = null
        viewModelScope.launch {
            val res = onlineRepo.joinRoom(roomCode, p.selectedCarId, p.selectedPaintId)
            _onlineBusy.value = false
            res.onSuccess { room ->
                _activeRoom.value = room
                observeRoom(room.roomCode)
            }.onFailure { err ->
                _onlineError.value = err.message ?: "Não foi possível entrar na sala."
            }
        }
    }

    private fun observeRoom(roomCode: String) {
        roomObserverJob?.cancel()
        onlineRaceStartedForRoom = null
        roomObserverJob = viewModelScope.launch {
            onlineRepo.observeRoom(roomCode) { msg ->
                _onlineError.value = msg
            }.collect { room ->
                _activeRoom.value = room
                if (room == null) {
                    stopTelemetryLoop()
                    return@collect
                }
                val isHost = room.hostUid == userId
                // Feed live opponent telemetry during racing
                val oppState = if (isHost) room.guestState else room.hostState
                if (oppState != null && room.status == "RACING") {
                    raceEngine.applyRemoteTelemetry(oppState)
                }
                // Auto-launch both devices when host sets room status to RACING
                if (room.status == "RACING" && onlineRaceStartedForRoom != room.roomCode) {
                    onlineRaceStartedForRoom = room.roomCode
                    launchOnlineRaceFromRoom(room, isHost)
                }
            }
        }
    }

    private fun launchOnlineRaceFromRoom(room: OnlineRoomData, isHost: Boolean) {
        val p = _progress.value
        val track = GameCatalog.trackById(room.trackId)
        val oppState = if (isHost) room.guestState else room.hostState
        val oppName = if (isHost) (room.guestName ?: "Desafiante") else room.hostName
        applyEngineConfig(track.id, p.selectedCarId, p.selectedPaintId, p.customization)
        _isPaused.value = false
        _raceResult.value = null
        clearInputs()
        _screen.value = GameScreen.RACING
        raceEngine.startOnlineRace(
            track = track,
            laps = room.laps,
            isHost = isHost,
            opponentName = oppName,
            opponentCarId = oppState?.carId ?: "strada_gt",
            opponentPaintId = oppState?.paintId ?: "cyan"
        )
        startTelemetryLoop(room.roomCode, isHost)
    }

    private fun startTelemetryLoop(roomCode: String, isHost: Boolean) {
        telemetryLoopJob?.cancel()
        telemetryLoopJob = viewModelScope.launch {
            while (isActive && raceEngine.isOnlineRace && _screen.value == GameScreen.RACING) {
                val snap = raceEngine.buildPlayerTelemetry(userId, displayName, ready = true)
                onlineRepo.pushTelemetry(roomCode, isHost, snap)
                delay(140L)
            }
        }
    }

    private fun stopTelemetryLoop() {
        telemetryLoopJob?.cancel()
        telemetryLoopJob = null
    }

    fun updateOnlineRoomConfig(trackId: String, laps: Int) {
        val room = _activeRoom.value ?: return
        if (room.hostUid != userId) return
        viewModelScope.launch {
            onlineRepo.updateLobbyConfig(room.roomCode, trackId, laps)
        }
    }

    fun toggleOnlineReady() {
        val room = _activeRoom.value ?: return
        val isHost = room.hostUid == userId
        val curr = if (isHost) room.hostState else room.guestState ?: return
        val updated = curr.copy(ready = !curr.ready)
        viewModelScope.launch {
            onlineRepo.setReadyState(room.roomCode, isHost, updated)
        }
    }

    fun startOnlineRoomRace() {
        val room = _activeRoom.value ?: return
        if (room.hostUid != userId || room.guestUid.isNullOrBlank()) return
        _onlineBusy.value = true
        viewModelScope.launch {
            val res = onlineRepo.startRoomRace(room.roomCode)
            _onlineBusy.value = false
            if (res.isFailure) {
                _onlineError.value = "Não foi possível iniciar a corrida online."
            }
        }
    }

    fun leaveOnlineRoom() {
        val room = _activeRoom.value
        stopTelemetryLoop()
        roomObserverJob?.cancel()
        onlineRaceStartedForRoom = null
        _activeRoom.value = null
        if (room != null) {
            val isHost = room.hostUid == userId
            viewModelScope.launch {
                onlineRepo.leaveOrCloseRoom(room.roomCode, isHost)
            }
        }
    }

    fun restartCurrentRace() {
        val activeChapter = raceEngine.activeStoryChapter
        val activeStage = raceEngine.activeCareerStage
        when {
            raceEngine.isOnlineRace -> openOnlineLobby()
            activeChapter != null -> startStoryChapter(activeChapter, raceEngine.activeStoryChoice)
            activeStage != null -> startCareerStage(activeStage.id)
            else -> startRace()
        }
    }

    fun startNextCareerStage(afterStageId: String) {
        val next = GameCatalog.nextCareerStage(afterStageId)
        if (next != null) {
            startCareerStage(next.id)
        } else {
            openCareer()
        }
    }

    fun pauseRace() {
        if (_screen.value != GameScreen.RACING) return
        _isPaused.value = true
        clearInputs()
        raceEngine.setMode(RacePhase.PAUSED)
    }

    fun resumeRace() {
        if (_screen.value != GameScreen.RACING) return
        _isPaused.value = false
        raceEngine.setMode(RacePhase.RACING)
    }

    fun toggleSound() {
        val next = !_progress.value.soundEnabled
        soundEngine.enabled = next
        viewModelScope.launch {
            val res = repository.setSoundEnabled(next)
            if (res.isFailure) _syncError.value = "Erro ao salvar preferência de som."
        }
    }

    fun toggleControlMode() {
        val next = if (_progress.value.controlMode == ControlMode.BUTTONS) {
            ControlMode.TILT
        } else {
            ControlMode.BUTTONS
        }
        raceEngine.input.useTilt = (next == ControlMode.TILT)
        viewModelScope.launch {
            val res = repository.setControlMode(next)
            if (res.isFailure) _syncError.value = "Erro ao salvar preferência de controle."
        }
    }

    fun updateTiltSteer(value: Float) {
        raceEngine.input.tiltSteer = value.coerceIn(-1f, 1f)
    }

    fun onGarageDrag(dxRad: Float, dyRad: Float) {
        raceEngine.addGarageDrag(dxRad, dyRad)
    }

    fun clearInputs() {
        raceEngine.input.steerLeft = false
        raceEngine.input.steerRight = false
        raceEngine.input.brakeDrift = false
        raceEngine.input.throttlePressed = false
        raceEngine.input.reversePressed = false
        raceEngine.input.nitroPressed = false
    }

    private fun handleRaceFinished(rawResult: RaceResult) {
        stopTelemetryLoop()
        viewModelScope.launch {
            if (rawResult.isOnlineRace) {
                val room = _activeRoom.value
                if (room != null) {
                    val isHost = room.hostUid == userId
                    val oppUid = if (isHost) room.guestUid ?: userId else room.hostUid
                    val winnerUid = if (rawResult.onlineWon) userId else oppUid
                    val snap = raceEngine.buildPlayerTelemetry(userId, displayName, ready = true)
                    onlineRepo.finishRoom(room.roomCode, winnerUid, isHost, snap)
                }
            }

            val choiceBonus = if (rawResult.storyObjectiveMet) {
                raceEngine.activeStoryChoice?.bonusCoins ?: 0
            } else 0

            val summaryRes = repository.recordRaceCompletion(
                trackId = rawResult.trackId,
                position = rawResult.position,
                totalTimeMs = rawResult.totalTimeMs,
                bestLapMs = rawResult.bestLapMs,
                baseCoinsEarned = rawResult.coinsCollected + rawResult.positionBonus + rawResult.driftBonusCoins,
                careerStageId = rawResult.careerStageId,
                storyChapterId = rawResult.storyChapterId,
                storyObjectiveMet = rawResult.storyObjectiveMet,
                driftPoints = rawResult.driftPoints,
                storyChoiceBonusCoins = choiceBonus
            )
            summaryRes.onSuccess { summary ->
                _raceResult.value = rawResult.copy(
                    isNewRaceRecord = summary.isNewRaceRecord,
                    isNewLapRecord = summary.isNewLapRecord,
                    starsEarned = summary.starsEarned,
                    careerBonusCoins = summary.careerBonusCoins,
                    unlockedNextStageName = summary.unlockedNextStageName,
                    unlockedCarNames = summary.unlockedCarNames,
                    storyRewardCoins = summary.storyRewardCoins,
                    unlockedNextChapterTitle = summary.unlockedNextChapterTitle,
                    storyCompletedNow = summary.storyCompletedNow
                )
            }.onFailure {
                _syncError.value = "Não foi possível salvar o resultado na nuvem."
                _raceResult.value = rawResult
            }
            _screen.value = GameScreen.RESULT
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopTelemetryLoop()
        roomObserverJob?.cancel()
        soundEngine.release()
    }

    companion object {
        private const val KEY_APPEAR_OFFLINE = "appear_offline"
    }
}

fun formatRaceTime(ms: Long): String {
    if (ms <= 0L) return "00:00.00"
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val centis = (ms % 1000L) / 10L
    return "%02d:%02d.%02d".format(mins, secs, centis)
}
