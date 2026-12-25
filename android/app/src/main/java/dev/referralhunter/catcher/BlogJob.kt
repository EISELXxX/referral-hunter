package dev.referralhunter.catcher

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlin.concurrent.thread

/** Android сам запускает проверку блогов, когда есть интернет, даже если приложение закрыто. */
class BlogJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "blogs") {
            runCatching { Blogs(applicationContext).check() }
            Handler(Looper.getMainLooper()).post {
                CatcherService.onChange?.invoke()
                jobFinished(params, false)
            }
        }
        return true
    }

    /** Связь пропала: Android повторит проверку позже. */
    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val REGULAR = 1
        private const val SOON = 2
        private const val WANTED = "wanted"

        /** Все блоги вместе - около половины мегабайта, это до 4 МБ в сутки. */
        private const val PERIOD = 3 * 60 * 60_000L

        private fun prefs(context: Context) = context.getSharedPreferences("blogs", Context.MODE_PRIVATE)
        private fun jobs(context: Context) = context.getSystemService(JobScheduler::class.java)
        private fun job(context: Context, id: Int) = JobInfo.Builder(id, ComponentName(context, BlogJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)

        fun isWanted(context: Context): Boolean = prefs(context).getBoolean(WANTED, true)

        fun setWanted(context: Context, on: Boolean) {
            prefs(context).edit().putBoolean(WANTED, on).apply()
            schedule(context)
        }

        /** Повторный вызов ничего не сбивает: уже назначенную проверку не трогаем. */
        fun schedule(context: Context) {
            if (!isWanted(context)) jobs(context).cancelAll()
            else if (jobs(context).getPendingJob(REGULAR) == null) jobs(context).schedule(job(context, REGULAR).setPeriodic(PERIOD).build())
        }

        /** Android откладывает проверки редко открываемых приложений. Когда экран открыт, ждать незачем. */
        fun checkIfOld(context: Context, now: Long = System.currentTimeMillis()) {
            val last = Blogs.lastCheck(context)?.at ?: 0
            if (isWanted(context) && now - last > PERIOD) jobs(context).schedule(job(context, SOON).setMinimumLatency(0).build())
        }
    }
}
