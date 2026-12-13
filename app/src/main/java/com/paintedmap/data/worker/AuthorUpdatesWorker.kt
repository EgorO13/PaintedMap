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
import androidx.hilt.work.HiltWorker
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
import com.paintedmap.domain.model.LoadResult
import com.paintedmap.domain.model.NetworkError
import com.paintedmap.domain.repository.UserRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

@HiltWorker
class AuthorUpdatesWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val userRepository: UserRepository
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "AuthorUpdatesWorker"
        private const val CHANNEL_ID = "author_updates"
        private const val WORK_NAME = "sync_author_updates"
        private const val ARG_USER_ID = "user_id"
        private const val PROG_CUR = "progress"
        private const val PROG_MAX = "total"

        fun schedulePeriodic(context: Context, userId: Int = 1) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<AuthorUpdatesWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(workDataOf(ARG_USER_ID to userId))
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Старт фоновой синхронизации")
        val userId = inputData.getInt(ARG_USER_ID, 1)

        return try {
            val subsRefresh = userRepository.refreshSubscriptions(userId = userId, force = true)
            if (subsRefresh is LoadResult.Failure) {
                return handleFailure(subsRefresh.error)
            }

            val authors = userRepository.observeSubscriptions(userId).first().data
            createNotificationChannel()

            authors.forEachIndexed { index, author ->
                val oldIds = userRepository.observeUserRegions(author.userId).first().data

                val regionsRefresh = userRepository.refreshUserRegions(userId = author.userId, force = true)
                if (regionsRefresh is LoadResult.Success) {
                    val newIds = userRepository.observeUserRegions(author.userId).first().data
                    val added = newIds - oldIds

                    if (oldIds.isNotEmpty() && added.isNotEmpty()) {
                        Log.d(TAG, "Новые регионы у ${author.userName}: $added")
                        showNotification(author.userId, author.userName, added)
                    }
                }

                val progress = index + 1
                setProgress(workDataOf(PROG_CUR to progress, PROG_MAX to authors.size))
                Log.d(TAG, "Проверено: $progress из ${authors.size} (${author.userName})")
            }

            Log.d(TAG, "Синхронизация завершена")
            Result.success()
        } catch (e: CancellationException) {
            Log.w(TAG, "Синхронизация отменена")
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Неизвестная ошибка: ${e.message}", e)
            Result.failure()
        }
    }

    private fun handleFailure(error: NetworkError): Result {
        val isTransient = error is NetworkError.Unavailable || error is NetworkError.RateLimited
        return if (isTransient) Result.retry() else Result.failure()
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