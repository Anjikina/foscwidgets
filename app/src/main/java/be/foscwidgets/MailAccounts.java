package be.foscwidgets;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Account data and credentials stay encrypted on this device. Only the aggregate badge is cached separately. */
final class MailAccounts {
    static final String SAMSUNG_EMAIL = "com.samsung.android.email.provider";
    static final String TELENET = "Telenet", GMAIL = "Gmail", MICROSOFT = "Microsoft 365";
    static final int PERIODIC_JOB = 41801, NOW_JOB = 41802;
    static final int DEFAULT_INTERVAL_MINUTES = 15;
    static final int[] INTERVAL_OPTIONS = {1, 5, 10, 15, 30, 60, 120};
    static final String INTERVAL_KEY = "interval_minutes";
    private static final String KEY = "foscwidgets.mail.accounts.v1";
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("mail_accounts", Context.MODE_PRIVATE); }
    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        java.security.Key existing = ks.getKey(KEY, null);
        if(existing instanceof SecretKey) return (SecretKey) existing;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return g.generateKey();
    }
    static synchronized JSONArray read(Context c) throws Exception {
        String stored = prefs(c).getString("encrypted", null);
        if(stored == null) return new JSONArray();
        String[] parts = stored.split(":", 2);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
        return new JSONArray(new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8));
    }
    private static synchronized void write(Context c, JSONArray accounts) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        String encrypted = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipher.doFinal(accounts.toString().getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
        boolean unread = false;
        int enabled = 0;
        for(int i=0; i<accounts.length(); i++) {
            JSONObject a = accounts.getJSONObject(i);
            if(a.optBoolean("enabled", true)) {
                enabled++;
                unread |= a.optInt("count", -1)>0;
            }
        }
        if(!prefs(c).edit().putString("encrypted", encrypted).putBoolean("active", enabled > 0)
                .putBoolean("unread", unread).commit()) throw new IllegalStateException("Account niet opgeslagen");
    }
    static JSONObject account(String provider, String address) throws Exception {
        return new JSONObject().put("id", UUID.randomUUID().toString()).put("provider", provider)
            .put("address", address).put("enabled", true).put("count", -1);
    }
    static synchronized void add(Context c, JSONObject account) throws Exception {
        JSONArray array = read(c);
        if(array.length()>=12) throw new IllegalStateException("Maximaal 12 accounts");
        // Reconnecting an existing mailbox replaces its old credentials.
        JSONArray next = new JSONArray();
        for(int i=0;i<array.length();i++) {
            JSONObject a=array.getJSONObject(i);
            if(!a.optString("provider").equals(account.optString("provider")) ||
               !a.optString("address").equalsIgnoreCase(account.optString("address"))) next.put(a);
        }
        next.put(account);
        write(c,next);
    }
    static synchronized void change(Context c, String id, Boolean enabled) throws Exception {
        JSONArray array=read(c), next=new JSONArray();
        for(int i=0;i<array.length();i++) {
            JSONObject a=array.getJSONObject(i);
            if(!id.equals(a.optString("id"))) next.put(a);
            else if(enabled!=null) next.put(a.put("enabled",enabled));
        }
        write(c,next);
    }
    static synchronized void record(Context c, JSONObject result) throws Exception {
        JSONArray array=read(c);
        for(int i=0;i<array.length();i++) {
            JSONObject current=array.getJSONObject(i);
            if(current.optString("id").equals(result.optString("id")) && current.optBoolean("enabled",true)) {
                // Preserve newer account edits and never resurrect a removed or disabled account.
                current.put("count",result.optInt("count",-1)).put("error",result.optString("error"))
                    .put("last",result.optLong("last",0));
                if(result.has("refresh")) current.put("refresh",result.getString("refresh"));
                if(result.has("access")) current.put("access",result.getString("access")).put("expiry",result.optLong("expiry"));
                write(c,array);
                return;
            }
        }
    }
    static int validInterval(int minutes) {
        for(int option:INTERVAL_OPTIONS) if(minutes==option) return minutes;
        return DEFAULT_INTERVAL_MINUTES;
    }
    static int intervalMinutes(Context c) {
        return validInterval(prefs(c).getInt(INTERVAL_KEY,DEFAULT_INTERVAL_MINUTES));
    }
    static long backgroundIntervalMillis(int minutes) {
        return Math.max(15,validInterval(minutes))*60000L;
    }
    static void setIntervalMinutes(Context c,int minutes) {
        prefs(c).edit().putInt(INTERVAL_KEY,validInterval(minutes)).apply();
        schedule(c,true);
    }
    static String intervalLabel(int minutes) {
        return minutes==60?"1 uur":minutes==120?"2 uur":minutes+" min";
    }
    static String revision(Context c) { return prefs(c).getString("encrypted",""); }
    static boolean active(Context c) { return prefs(c).getBoolean("active",false); }
    static boolean unread(Context c) { return prefs(c).getBoolean("unread",false); }
    static boolean hasDot(Context c, JSONObject item, java.util.Set<String> androidPackages) {
        if(!"app".equals(item.optString("type"))) return false;
        ComponentName target=ComponentName.unflattenFromString(item.optString("value"));
        if(target!=null && SAMSUNG_EMAIL.equals(target.getPackageName()) && active(c)) return unread(c);
        return NotificationDots.hasDot(item,androidPackages);
    }
    static void updateWidgets(Context c) {
        for(int id:WidgetProvider.allIds(c)) WidgetProvider.update(c,id);
    }
    static void schedule(Context c, boolean now) {
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        if(scheduler==null) return;
        if(!active(c)) {
            scheduler.cancel(PERIODIC_JOB); scheduler.cancel(NOW_JOB); return;
        }
        ComponentName service=new ComponentName(c,MailCheckJob.class);
        long period=backgroundIntervalMillis(intervalMinutes(c));
        JobInfo existing=scheduler.getPendingJob(PERIODIC_JOB);
        if(existing==null || existing.getIntervalMillis()!=period) {
            scheduler.schedule(new JobInfo.Builder(PERIODIC_JOB, service)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(period)
                .setPersisted(true).build());
        }
        if(now && scheduler.getPendingJob(NOW_JOB)==null) {
            scheduler.schedule(new JobInfo.Builder(NOW_JOB,service)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(1000L).build());
        }
    }
}
