package org.foodbridge.app.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.VolunteerTaskDto

@Entity(tableName = "cached_donations")
data class CachedDonationEntity(
    @PrimaryKey val id: String,
    val donorOrgId: String? = null,
    val donorOrgName: String? = null,
    val donorType: String = "DONOR",
    val donorCategory: String = "BUSINESS",
    val foodSourceType: String = "COMMERCIAL_PREPARED",
    val isUnopenedPackaged: Boolean? = null,
    val packageExpiryDate: String? = null,
    val donorDisplayLabel: String? = null,
    val isLocationMasked: Boolean = false,
    val complianceNotice: String? = null,
    val title: String,
    val foodCategory: String,
    val vegNonVeg: String,
    val totalQuantity: Double,
    val availableQuantity: Double,
    val claimedQuantity: Double = 0.0,
    val unit: String,
    val estimatedPortions: Int = 1,
    val preparationTimestamp: String = "",
    val consumeByTimestamp: String = "",
    val pickupStartTimestamp: String = "",
    val pickupEndTimestamp: String = "",
    val storageConditionDeclared: String = "AMBIENT",
    val allergensCsv: String = "",
    val pickupAddress: String,
    val latitude: Double = 9.9816,
    val longitude: Double = 76.2798,
    val donorDropoffPossible: Boolean = false,
    val state: String,
    val rescueRound: Int = 1,
    val safetyFlagCount: Int = 0,
    val humanListingConfirmed: Boolean = true,
    val additionalNotes: String? = null,
    val photoUrlsCsv: String = "",
    val createdAt: String = "",
    val cachedAtTimestamp: Long = System.currentTimeMillis()
) {
    fun toDto(): DonationDto = DonationDto(
        id = id,
        donorOrgId = donorOrgId,
        donorOrgName = donorOrgName,
        donorType = donorType,
        donorCategory = donorCategory,
        foodSourceType = foodSourceType,
        isUnopenedPackaged = isUnopenedPackaged,
        packageExpiryDate = packageExpiryDate,
        donorDisplayLabel = donorDisplayLabel,
        isLocationMasked = isLocationMasked,
        complianceNotice = complianceNotice,
        title = title,
        foodCategory = foodCategory,
        vegNonVeg = vegNonVeg,
        totalQuantity = totalQuantity,
        availableQuantity = availableQuantity,
        claimedQuantity = claimedQuantity,
        unit = unit,
        estimatedPortions = estimatedPortions,
        preparationTimestamp = preparationTimestamp,
        consumeByTimestamp = consumeByTimestamp,
        pickupStartTimestamp = pickupStartTimestamp,
        pickupEndTimestamp = pickupEndTimestamp,
        storageConditionDeclared = storageConditionDeclared,
        allergensDeclared = allergensCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        pickupAddress = pickupAddress,
        latitude = latitude,
        longitude = longitude,
        donorDropoffPossible = donorDropoffPossible,
        state = state,
        rescueRound = rescueRound,
        safetyFlagCount = safetyFlagCount,
        humanListingConfirmed = humanListingConfirmed,
        additionalNotes = additionalNotes,
        photoUrls = photoUrlsCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() },
        createdAt = createdAt
    )

    companion object {
        fun fromDto(dto: DonationDto): CachedDonationEntity = CachedDonationEntity(
            id = dto.id,
            donorOrgId = dto.donorOrgId,
            donorOrgName = dto.donorOrgName,
            donorType = dto.donorType,
            donorCategory = dto.donorCategory,
            foodSourceType = dto.foodSourceType,
            isUnopenedPackaged = dto.isUnopenedPackaged,
            packageExpiryDate = dto.packageExpiryDate,
            donorDisplayLabel = dto.donorDisplayLabel,
            isLocationMasked = dto.isLocationMasked,
            complianceNotice = dto.complianceNotice,
            title = dto.title,
            foodCategory = dto.foodCategory,
            vegNonVeg = dto.vegNonVeg,
            totalQuantity = dto.totalQuantity,
            availableQuantity = dto.availableQuantity,
            claimedQuantity = dto.claimedQuantity,
            unit = dto.unit,
            estimatedPortions = dto.estimatedPortions,
            preparationTimestamp = dto.preparationTimestamp,
            consumeByTimestamp = dto.consumeByTimestamp,
            pickupStartTimestamp = dto.pickupStartTimestamp,
            pickupEndTimestamp = dto.pickupEndTimestamp,
            storageConditionDeclared = dto.storageConditionDeclared,
            allergensCsv = dto.allergensDeclared.joinToString(","),
            pickupAddress = dto.pickupAddress,
            latitude = dto.latitude,
            longitude = dto.longitude,
            donorDropoffPossible = dto.donorDropoffPossible,
            state = dto.state,
            rescueRound = dto.rescueRound,
            safetyFlagCount = dto.safetyFlagCount,
            humanListingConfirmed = dto.humanListingConfirmed,
            additionalNotes = dto.additionalNotes,
            photoUrlsCsv = dto.photoUrls.joinToString("|"),
            createdAt = dto.createdAt
        )
    }
}

@Entity(tableName = "cached_tasks")
data class CachedTaskEntity(
    @PrimaryKey val taskId: String,
    val claimId: String,
    val channelType: String,
    val status: String,
    val donationId: String,
    val donationTitle: String,
    val donorLabel: String,
    val foodSourceType: String,
    val portions: Int,
    val claimedQuantity: Double,
    val collectedQuantity: Double,
    val deliveredQuantity: Double,
    val confirmedQuantity: Double,
    val pickupAddress: String,
    val pickupLat: Double,
    val pickupLon: Double,
    val dropoffAddress: String,
    val dropoffLat: Double,
    val dropoffLon: Double,
    val distanceKm: Double,
    val estimatedMinutes: Int,
    val consumeBy: String,
    val cachedAtTimestamp: Long = System.currentTimeMillis()
) {
    fun toDto(): VolunteerTaskDto = VolunteerTaskDto(
        taskId = taskId,
        claimId = claimId,
        channelType = channelType,
        status = status,
        donationId = donationId,
        donationTitle = donationTitle,
        donorLabel = donorLabel,
        foodSourceType = foodSourceType,
        portions = portions,
        claimedQuantity = claimedQuantity,
        collectedQuantity = collectedQuantity,
        deliveredQuantity = deliveredQuantity,
        confirmedQuantity = confirmedQuantity,
        pickupAddress = pickupAddress,
        pickupLat = pickupLat,
        pickupLon = pickupLon,
        dropoffAddress = dropoffAddress,
        dropoffLat = dropoffLat,
        dropoffLon = dropoffLon,
        distanceKm = distanceKm,
        estimatedMinutes = estimatedMinutes,
        consumeBy = consumeBy
    )

    companion object {
        fun fromDto(dto: VolunteerTaskDto): CachedTaskEntity = CachedTaskEntity(
            taskId = dto.taskId,
            claimId = dto.claimId,
            channelType = dto.channelType,
            status = dto.status,
            donationId = dto.donationId,
            donationTitle = dto.donationTitle,
            donorLabel = dto.donorLabel,
            foodSourceType = dto.foodSourceType,
            portions = dto.portions,
            claimedQuantity = dto.claimedQuantity,
            collectedQuantity = dto.collectedQuantity,
            deliveredQuantity = dto.deliveredQuantity,
            confirmedQuantity = dto.confirmedQuantity,
            pickupAddress = dto.pickupAddress,
            pickupLat = dto.pickupLat,
            pickupLon = dto.pickupLon,
            dropoffAddress = dto.dropoffAddress,
            dropoffLat = dto.dropoffLat,
            dropoffLon = dto.dropoffLon,
            distanceKm = dto.distanceKm,
            estimatedMinutes = dto.estimatedMinutes,
            consumeBy = dto.consumeBy
        )
    }
}

@Dao
interface CachedDonationDao {
    @Query("SELECT * FROM cached_donations ORDER BY cachedAtTimestamp DESC")
    fun getAllCachedDonations(): Flow<List<CachedDonationEntity>>

    @Query("SELECT * FROM cached_donations ORDER BY cachedAtTimestamp DESC")
    suspend fun getAllSnapshot(): List<CachedDonationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(donations: List<CachedDonationEntity>)

    @Query("DELETE FROM cached_donations")
    suspend fun clearAll()
}

@Dao
interface CachedTaskDao {
    @Query("SELECT * FROM cached_tasks ORDER BY cachedAtTimestamp DESC")
    fun getAllCachedTasks(): Flow<List<CachedTaskEntity>>

    @Query("SELECT * FROM cached_tasks ORDER BY cachedAtTimestamp DESC")
    suspend fun getAllSnapshot(): List<CachedTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<CachedTaskEntity>)

    @Query("DELETE FROM cached_tasks")
    suspend fun clearAll()
}

@Database(
    entities = [CachedDonationEntity::class, CachedTaskEntity::class],
    version = 2,
    exportSchema = false
)
abstract class FoodBridgeDatabase : RoomDatabase() {
    abstract fun cachedDonationDao(): CachedDonationDao
    abstract fun cachedTaskDao(): CachedTaskDao
}
