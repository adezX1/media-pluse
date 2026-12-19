package com.gifted.mediapulse.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AudioDao {
    @Query("SELECT * FROM downloaded_tracks ORDER BY downloadedAtMillis DESC")
    fun observeDownloadedTracks(): Flow<List<DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks WHERE id = :id LIMIT 1")
    suspend fun getDownloadedTrackById(id: String): DownloadedTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadedTrack(track: DownloadedTrackEntity)

    @Query("DELETE FROM downloaded_tracks WHERE id = :id")
    suspend fun deleteDownloadedTrack(id: String)

    @Query("SELECT * FROM downloaded_videos ORDER BY downloadedAtMillis DESC")
    fun observeDownloadedVideos(): Flow<List<DownloadedVideoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadedVideo(video: DownloadedVideoEntity)

    @Query("DELETE FROM downloaded_videos WHERE trackId = :trackId")
    suspend fun deleteDownloadedVideo(trackId: String)

    @Query("DELETE FROM downloaded_videos WHERE mediaUri = :mediaUri")
    suspend fun deleteDownloadedVideoByUri(mediaUri: String)

    @Query("SELECT * FROM imported_audio ORDER BY importedAtMillis DESC")
    fun observeImportedAudio(): Flow<List<ImportedAudioEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertImportedAudio(track: ImportedAudioEntity)

    @Query("DELETE FROM imported_audio WHERE id = :id")
    suspend fun deleteImportedAudio(id: String)

    @Query("DELETE FROM imported_audio WHERE contentUri = :contentUri")
    suspend fun deleteImportedAudioByUri(contentUri: String)

    @Query("SELECT * FROM search_history ORDER BY searchedAtMillis DESC LIMIT 12")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchQuery(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearchQuery(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    @Query("SELECT * FROM video_progress")
    fun observeAllVideoProgress(): Flow<List<VideoProgressEntity>>

    @Query("SELECT * FROM video_progress WHERE mediaUri = :mediaUri LIMIT 1")
    suspend fun getVideoProgress(mediaUri: String): VideoProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideoProgress(progress: VideoProgressEntity)

    @Query("DELETE FROM video_progress WHERE mediaUri = :mediaUri")
    suspend fun deleteVideoProgress(mediaUri: String)

    @Query("SELECT * FROM imported_videos ORDER BY importedAtMillis DESC")
    fun observeImportedVideos(): Flow<List<ImportedVideoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertImportedVideo(video: ImportedVideoEntity)

    @Query("DELETE FROM imported_videos WHERE id = :id")
    suspend fun deleteImportedVideo(id: String)

    @Query("DELETE FROM imported_videos WHERE contentUri = :contentUri")
    suspend fun deleteImportedVideoByUri(contentUri: String)

    @Query("SELECT * FROM device_folders ORDER BY addedAtMillis DESC")
    fun observeDeviceFolders(): Flow<List<DeviceFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDeviceFolder(folder: DeviceFolderEntity)

    @Query("DELETE FROM device_folders WHERE treeUri = :treeUri")
    suspend fun deleteDeviceFolder(treeUri: String)
}
