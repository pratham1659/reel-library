package com.reel_library.app.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Persistent folder entity grouping saved reels with a curated set of general,
 * recognizable tags for automatic routing and cleaner discovery.
 */
@Serializable
@Entity(
    tableName = "folders",
    indices = [
        Index(value = ["name"], unique = true),
        Index(value = ["sortOrder"])
    ]
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val iconKey: String = "folder",
    val colorHex: String = "#3B82F6",
    val tagsJson: String = "[]", // Serialized List<String> of canonical tags assigned to this folder
    val isContentFolder: Boolean = false,
    val isDefault: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)
