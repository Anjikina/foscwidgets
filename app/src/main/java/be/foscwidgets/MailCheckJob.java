package be.foscwidgets;

import android.app.job.JobParameters;
import android.app.job.JobService;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.concurrent.*;
import java.util.HashMap;

/** Android's scheduler performs network checks without posting an Android notification. */
public class MailCheckJob extends JobService {
    private static final ExecutorService EXECUTOR=Executors.newSingleThreadExecutor();
    private final HashMap<Integer,Future<?>> tasks=new HashMap<>();
    @Override public boolean onStartJob(JobParameters params) {
        Future<?> future=EXECUTOR.submit(() -> {
            boolean retry=false;
            try {
                JSONArray accounts=MailAccounts.read(this);
                for(int i=0;i<accounts.length() && !Thread.currentThread().isInterrupted();i++) {
                    JSONObject account=accounts.getJSONObject(i);
                    if(!account.optBoolean("enabled",true)) continue;
                    try { MailProtocol.refresh(this,account); }
                    catch(InterruptedException stopped) { Thread.currentThread().interrupt(); break; }
                    catch(Exception failure) {
                        // A failed check is not evidence that the inbox is empty. Retain the last good count.
                        account.put("error","Controle mislukt. Controleer verbinding of koppel opnieuw.");
                    }
                    if(!Thread.currentThread().isInterrupted()) MailAccounts.record(this,account);
                }
                MailAccounts.updateWidgets(this);
            } catch(Exception failure) { retry=true; }
            if(!Thread.currentThread().isInterrupted()) {
                final boolean reschedule=retry;
                new android.os.Handler(getMainLooper()).post(() -> {
                    tasks.remove(params.getJobId());
                    jobFinished(params,reschedule);
                });
            }
        });
        tasks.put(params.getJobId(),future);
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        Future<?> future=tasks.remove(params.getJobId());
        if(future!=null) future.cancel(true);
        return MailAccounts.active(this);
    }
}
