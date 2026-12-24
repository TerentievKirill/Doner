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
    static final int SYNC = 17003;
    private static final java.util.concurrent.locks.ReentrantLock LOCK=new java.util.concurrent.locks.ReentrantLock();
    static volatile String stage="";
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
                .setRequiredNetworkType(prefs(c).getBoolean("wifi_only",true)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY)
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

    static boolean allowedNetwork(Context c){
        android.net.ConnectivityManager cm=c.getSystemService(android.net.ConnectivityManager.class);
        return cm!=null&&cm.getActiveNetwork()!=null&&!cm.isActiveNetworkMetered();
    }
    static boolean syncNow(Context c){
        if(!Environment.isExternalStorageManager())return false;
        JobInfo job=new JobInfo.Builder(SYNC,new ComponentName(c,ScanJob.class))
            .setRequiredNetworkType(prefs(c).getBoolean("wifi_only",true)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY).build();
        return c.getSystemService(JobScheduler.class).schedule(job)==JobScheduler.RESULT_SUCCESS;
    }
    static void cancel(Context c) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        scheduler.cancel(PERIODIC);
        scheduler.cancel(SYNC);
    }

    @Override public boolean onStartJob(JobParameters p) {
        int id = p.getJobId();
        Thread worker = new Thread(() -> {
            boolean ok = false;
            boolean acquired=false;
            try {
                LOCK.lockInterruptibly();acquired=true;
                stage="Ищем книги…";prefs(this).edit().putLong("update_tick",System.nanoTime()).apply();
                BookScanner.Result result = BookScanner.scan(this);
                if(!SyncSettings.unchanged(this,result.revision))throw new InterruptedException();
                if (Thread.currentThread().isInterrupted()) return;
                JSONArray sample = new JSONArray();
                for (int i = 0; i < Math.min(100, result.books.size()); i++) sample.put(SyncSettings.folderLabel(this,new java.io.File(result.books.get(i))));
                prefs(this).edit().putInt("count", result.books.size())
                        .putInt("inaccessible", result.inaccessible)
                        .putString("sample", sample.toString())
                        .putLong("last_scan", System.currentTimeMillis()).remove("error").apply();
                if(id==SYNC||id==PERIODIC){
                    if(id==SYNC||prefs(this).getBoolean("automatic",false)){
                        stage="Проверяем и отправляем книги…";prefs(this).edit().putLong("update_tick",System.nanoTime()).apply();
                        CloudSync.run(this,result,id==PERIODIC);
                    }
                }
                ok = true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                String info=(e instanceof CloudAuth.ApiException||e.getClass()==java.io.IOException.class&&e.getMessage()!=null&&e.getMessage().matches("^[А-Яа-яЁё].*"))?e.getMessage():e.getClass().getSimpleName();
                prefs(this).edit().putString("error",info).apply();
            } finally {
                if(acquired){stage="";prefs(this).edit().putLong("update_tick",System.nanoTime()).apply();LOCK.unlock();}
                Thread current = Thread.currentThread();
                boolean retry = !ok && id==SYNC && Environment.isExternalStorageManager();
                main.post(() -> {
                    if (running.get(id) == current) {
                        running.remove(id);
                        jobFinished(p, retry);prefs(this).edit().putLong("update_tick",System.nanoTime()).apply();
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
