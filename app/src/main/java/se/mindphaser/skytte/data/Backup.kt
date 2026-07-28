package se.mindphaser.skytte.data

import kotlinx.serialization.Serializable
import java.util.Base64

/**
 * Serializable snapshot of all app data. [LocalDate] values are rendered as ISO-8601 strings so the
 * JSON stays human-readable and library-independent. Ids are Firestore document ids; foreign-key
 * ids are preserved so the file is a full backup, not just a report. (On import, each entry's id is
 * reused as the document id, so importing is an idempotent upsert — re-importing the same file
 * overwrites rather than duplicating.)
 *
 * Version 4 adds [images] (base64 JPEG blobs) and per-entity `photoIds`.
 */
@Serializable
data class BackupData(
    val version: Int = 4,
    val exportedAt: String,
    val weapons: List<WeaponDto>,
    val ammunition: List<AmmunitionDto>,
    val sessions: List<SessionDto>,
    val images: List<ImageDto> = emptyList(),
)

@Serializable
data class WeaponDto(
    val id: String,
    val name: String,
    val caliber: String,
    val notes: String,
    val photoIds: List<String> = emptyList(),
) {
    companion object {
        fun from(weapon: Weapon) =
            WeaponDto(weapon.id, weapon.name, weapon.caliber, weapon.notes, weapon.photoIds)
    }
}

@Serializable
data class AmmunitionDto(
    val id: String,
    val name: String,
    val caliber: String,
    val notes: String,
    val costPerRound: Double? = null,
    val photoIds: List<String> = emptyList(),
) {
    companion object {
        fun from(ammo: Ammunition) =
            AmmunitionDto(ammo.id, ammo.name, ammo.caliber, ammo.notes, ammo.costPerRound, ammo.photoIds)
    }
}

@Serializable
data class ImageDto(
    val id: String,
    val createdAt: Long,
    val bytes: String,
) {
    companion object {
        fun from(image: StoredImage) =
            ImageDto(image.id, image.createdAt, Base64.getEncoder().encodeToString(image.bytes))
    }
}

@Serializable
data class SessionDto(
    val id: String,
    val date: String,
    val location: String,
    val weaponId: String?,
    val ammunitionId: String?,
    val ammoCount: Int,
    val shootingType: String,
    val fee: Double? = null,
    val feeIncludesAmmo: Boolean = false,
    val photoIds: List<String> = emptyList(),
) {
    companion object {
        fun from(session: Session) = SessionDto(
            id = session.id,
            date = session.date.toString(),
            location = session.location,
            weaponId = session.weaponId,
            ammunitionId = session.ammunitionId,
            ammoCount = session.ammoCount,
            shootingType = session.shootingType,
            fee = session.fee,
            feeIncludesAmmo = session.feeIncludesAmmo,
            photoIds = session.photoIds,
        )
    }
}
