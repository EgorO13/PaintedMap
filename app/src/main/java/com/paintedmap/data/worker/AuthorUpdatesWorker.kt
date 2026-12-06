package com.paintedmap.data.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.room.Room
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.paintedmap.MainActivity
import com.paintedmap.R
import com.paintedmap.data.RussiaRegions
import com.paintedmap.data.local.AppDatabase
import com.paintedmap.data.local.MIGRATION_1_2
import com.paintedmap.data.local.SubscriptionEntity
import com.paintedmap.data.local.SyncStatus
import com.paintedmap.data.local.VisitedRegionEntity
import com.paintedmap.data.local.toEntity
import com.paintedmap.data.remote.RemoteUserDataSource
import com.paintedmap.data.remote.UserApiService
import com.paintedmap.data.remote.dto.ApiFailure
import com.paintedmap.data.remote.dto.UserDTO
import com.paintedmap.data.remote.network.NowTokenProvider
import com.paintedmap.data.remote.network.createHttpClient
import com.paintedmap.domain.model.NetworkError
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit

class AuthorUpdatesWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        // Тег для фильтрации логов
        private const val TAG = "AuthorUpdatesWorker"
        // Идентификатор канала уведомлений
        private const val CHANNEL_ID = "author_updates"
        // Уникальное имя фоновой задачи
        private const val WORK_NAME = "sync_author_updates"
        // Ключ адреса сервера
        private const val ARG_URL = "url"
        // Ключ ID текущего пользователя
        private const val ARG_USER_ID = "user_id"
        // Ключ текущего прогресса проверки
        private const val PROG_CUR = "progress"
        // Ключ общего числа авторов
        private const val PROG_MAX = "total"

        fun schedulePeriodic(context: Context, baseUrl: String, userId: Int = 1) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<AuthorUpdatesWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(workDataOf(ARG_URL to baseUrl, ARG_USER_ID to userId))
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                request
            )
        }
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Старт фоновой синхронизации")
        val baseUrl = inputData.getString(ARG_URL) ?: return Result.failure()
        val userId = inputData.getInt(ARG_USER_ID, 1)

        val db = Room.databaseBuilder(applicationContext, AppDatabase::class.java, "painted_map.db")
            .addMigrations(MIGRATION_1_2)
            .build()
        val dao = db.userDao()
        val httpClient = createHttpClient(Url(baseUrl), NowTokenProvider("token"))
        val remote = RemoteUserDataSource(UserApiService(httpClient))

        return try {
            val now = System.currentTimeMillis()
            val allAuthors = mutableListOf<UserDTO>()
            var cursor: String? = null
            do {
                val page = remote.getSubscriptions(userId = userId, cursor = cursor)
                allAuthors.addAll(page.items)
                cursor = page.nextCursor
            } while (cursor != null)

            if (dao.getUserOnce(userId) == null) {
                dao.upsertUser(remote.getUserById(userId).toEntity(now))
            }

            dao.replaceSubscriptions(
                followerId = userId,
                authors = allAuthors.map { it.toEntity(now) },
                links = allAuthors.map { SubscriptionEntity(userId, it.id, SyncStatus.SYNCED) }
            )

            val authors = dao.getSubscriptionsOnce(userId)
            createNotificationChannel()

            authors.forEachIndexed { index, author ->
                val oldIds = dao.getUserRegionIdsOnce(author.id).toSet()
                val newIds = remote.getUserRegions(author.id)
                dao.replaceUserRegions(
                    userId = author.id,
                    regions = newIds.map { VisitedRegionEntity(author.id, it, SyncStatus.SYNCED) }
                )

                val added = newIds.toSet() - oldIds
                if (oldIds.isNotEmpty() && added.isNotEmpty()) {
                    Log.d(TAG, "Новые регионы у ${author.name}: $added")
                    showNotification(author.id, author.name, added)
                }

                val progress = index + 1
                setProgress(workDataOf(PROG_CUR to progress, PROG_MAX to authors.size))
                Log.d(TAG, "Проверено: $progress из ${authors.size} (${author.name})")
            }

            Log.d(TAG, "Синхронизация завершена")
            Result.success()
        } catch (e: CancellationException) {
            Log.w(TAG, "Синхронизация отменена")
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка: ${e.message}", e)
            val isTransient = e is IOException ||
                    (e is ApiFailure && (e.error is NetworkError.Unavailable || e.error is NetworkError.RateLimited))
            if (isTransient) Result.retry() else Result.failure()
        } finally {
            httpClient.close()
            db.close()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Обновления подписок",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            applicationContext.getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }
    }

    private fun showNotification(authorId: Int, authorName: String, addedIds: Set<String>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val text = if (addedIds.size == 1) {
            val id = addedIds.first()
            val name = RussiaRegions.find { it.id == id }?.name ?: id
            "Посетил регион: $name"
        } else {
            "Посетил несколько регионов (${addedIds.size})"
        }

        val intent = Intent(
            Intent.ACTION_VIEW,
            "paintedmap://user/$authorId".toUri(),
            applicationContext,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            authorId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(authorName)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(authorId, notification)
    }
}