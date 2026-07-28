package se.mindphaser.skytte.data

/**
 * A downscaled JPEG stored as a Firestore Blob in `/users/{uid}/images/{id}`. Referenced from
 * entities via their `photoIds`; the image doc itself keeps no back-reference. [id] is a Firestore
 * document id; blank means "not yet persisted". Bytes must stay well under Firestore's 1 MiB
 * document limit (see ImageCodec).
 */
data class StoredImage(
    val id: String = "",
    val bytes: ByteArray,
    val createdAt: Long = System.currentTimeMillis()
) {
    // Identity is the document id; comparing byte arrays structurally is pointless here.
    override fun equals(other: Any?): Boolean = other is StoredImage && other.id == id
    override fun hashCode(): Int = id.hashCode()
}
