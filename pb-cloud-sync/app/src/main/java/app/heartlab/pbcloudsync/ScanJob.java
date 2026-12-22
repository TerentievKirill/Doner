package app.heartlab.pbcloudsync;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import org.json.JSONArray;

public final class ScanJob extends JobService {
    static final int PERIODIC = 17001;
    static final int MANUAL = 17002;
    static final String PREFS = "scan_state";
    private final java.util.Map<Integer,Thread> running = new java.util.HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean schedule(Context c) {
        if (!Environment.isExternalStorageManager()) return false;
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(PERIODIC) != null) return true;
        JobInfo job = new JobInfo.Builder(PERIODIC, new ComponentName(c, ScanJob.class))
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true).build();
        return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
    }

    static boolean scanNow(Context c) {
        if (!Environment.isExternalStorageManager()) return false;
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        JobInfo job = new JobInfo.Builder(MANUAL, new ComponentName(c, ScanJob.class))
                .setOverrideDeadline(0).build();
        return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
    }

    static void cancel(Context c) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        scheduler.cancel(PERIODIC);
    }

    @Override public boolean onStartJob(JobParameters p) {
        int id = p.getJobId();
        Thread worker = new Thread(() -> {
            boolean ok = false;
            try {
                BookScanner.Result result = BookScanner.scan();
                if (Thread.currentThread().isInterrupted()) return;
                JSONArray sample = new JSONArray();
                for (int i = 0; i < Math.min(100, result.books.size()); i++) sample.put(result.books.get(i));
                prefs(this).edit().putInt("count", result.books.size())
                        .putInt("inaccessible", result.inaccessible)
                        .putString("sample", sample.toString())
                        .putLong("last_scan", System.currentTimeMillis()).remove("error").apply();
                ok = true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                prefs(this).edit().putString("error", e.getClass().getSimpleName() + ": " + e.getMessage()).apply();
            } finally {
                Thread current = Thread.currentThread();
                boolean retry = !ok && Environment.isExternalStorageManager();
                main.post(() -> {
                    if (running.get(id) == current) {
                        running.remove(id);
                        jobFinished(p, retry);
                    }
                });
            }
        }, "pb-scan-" + id);
        running.put(id, worker);
        worker.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) {
        Thread worker = running.remove(p.getJobId());
        if (worker != null) worker.interrupt();
        return Environment.isExternalStorageManager();
    }
}
