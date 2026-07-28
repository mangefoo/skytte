package se.mindphaser.skytte.ui.sessions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import se.mindphaser.skytte.data.Ammunition
import se.mindphaser.skytte.data.Session
import se.mindphaser.skytte.data.Weapon
import se.mindphaser.skytte.data.images.ImageManager
import se.mindphaser.skytte.data.repo.AmmunitionRepository
import se.mindphaser.skytte.data.repo.SessionRepository
import se.mindphaser.skytte.data.repo.WeaponRepository
import se.mindphaser.skytte.ui.imageManager
import se.mindphaser.skytte.ui.repositories
import java.time.LocalDate

class SessionEditViewModel(
    private val sessionRepo: SessionRepository,
    weaponRepo: WeaponRepository,
    ammunitionRepo: AmmunitionRepository,
    val imageManager: ImageManager,
) : ViewModel() {

    var date by mutableStateOf(LocalDate.now())
    var location by mutableStateOf("")
    var weaponId: String? by mutableStateOf(null)
    var ammunitionId: String? by mutableStateOf(null)
    var ammoCountText by mutableStateOf("")
    var shootingType by mutableStateOf("")
    var feeText by mutableStateOf("")
    var feeIncludesAmmo by mutableStateOf(false)
    var photoIds by mutableStateOf<List<String>>(emptyList())
    var loaded by mutableStateOf(false)
        private set

    private var editingId: String? by mutableStateOf(null)

    // Image docs are persisted eagerly on pick (entity saves are fire-and-forget); these track
    // what to clean up when the edit ends without a save. See the orphan rule in PhotoSection.
    private var initialPhotoIds: List<String> = emptyList()
    private val addedIds = mutableListOf<String>()

    val weapons: StateFlow<List<Weapon>> =
        weaponRepo.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val ammunitionList: StateFlow<List<Ammunition>> =
        ammunitionRepo.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun load(id: String?) {
        if (loaded) return
        editingId = id
        if (id == null) {
            loaded = true
            return
        }
        viewModelScope.launch {
            sessionRepo.getSession(id)?.let { s ->
                date = s.date
                location = s.location
                weaponId = s.weaponId
                ammunitionId = s.ammunitionId
                ammoCountText = s.ammoCount.toString()
                shootingType = s.shootingType
                feeText = s.fee?.let {
                    String.format(java.util.Locale.forLanguageTag("sv-SE"), "%.2f", it)
                } ?: ""
                feeIncludesAmmo = s.feeIncludesAmmo
                photoIds = s.photoIds
                initialPhotoIds = s.photoIds
            }
            loaded = true
        }
    }

    val isEditing: Boolean get() = editingId != null

    fun onImageAdded(id: String) {
        addedIds += id
    }

    fun save(onDone: () -> Unit) {
        viewModelScope.launch {
            imageManager.delete(initialPhotoIds - photoIds.toSet())
            val s = Session(
                id = editingId ?: "",
                date = date,
                location = location.trim(),
                weaponId = weaponId,
                ammunitionId = ammunitionId,
                ammoCount = ammoCountText.toIntOrNull() ?: 0,
                shootingType = shootingType.trim(),
                fee = feeText.replace(',', '.').toDoubleOrNull(),
                feeIncludesAmmo = feeIncludesAmmo,
                photoIds = photoIds
            )
            sessionRepo.save(s)
            onDone()
        }
    }

    /** All non-save exits (back arrow, Avbryt, system back) — deletes photos added this edit. */
    fun cancel(onDone: () -> Unit) {
        imageManager.delete(addedIds.toList())
        onDone()
    }

    fun delete(onDone: () -> Unit) {
        val id = editingId ?: return
        viewModelScope.launch {
            imageManager.delete(addedIds.toList())
            sessionRepo.getSession(id)?.let {
                imageManager.delete(it.photoIds)
                sessionRepo.delete(it)
            }
            onDone()
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val repos = repositories()
                SessionEditViewModel(repos.sessions, repos.weapons, repos.ammunition, imageManager())
            }
        }
    }
}
