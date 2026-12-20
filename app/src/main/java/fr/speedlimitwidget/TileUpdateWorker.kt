package fr.speedlimitwidget

import android.content.Context
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters

/** Verification periodique : telecharge les tuiles de la position connue si necessaire. */
class TileUpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        if (!prefs.autoTileUpdate) return Result.success()
        val outcome = TileUpdateRunner.run(applicationContext, force = false)
        Log.d(TAG, "Verification periodique : ${outcome.status} ${outcome.message}")
        return if (outcome.status == TileUpdateRunner.Status.ERROR) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "TileUpdateWorker"
    }
}