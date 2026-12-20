package be.foscwidgets;

import android.app.Notification;
import android.content.Context;
import android.os.Build;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashSet;
import java.util.Collections;
import java.util.Set;

public final class BadgeListener extends NotificationListenerService {
    private android.content.BroadcastReceiver screenReceiver;
    private final android.os.Handler mailHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mailPrefsListener=(prefs,key) -> {
        if(MailAccounts.INTERVAL_KEY.equals(key) || "active".equals(key)) refreshFastTimer();
    };
    private long lastScreenCheck;
    private final Runnable fastMailCheck=new Runnable() {
        @Override public void run() {
            if(fastChecksAvailable()) {
                MailAccounts.schedule(BadgeListener.this,true);
                refreshFastTimer();
            }
        }
    };
    private boolean fastChecksAvailable() {
        android.os.PowerManager power=getSystemService(android.os.PowerManager.class);
        return screenReceiver!=null && MailAccounts.active(this) && MailAccounts.intervalMinutes(this)<15
                && power!=null && power.isInteractive();
    }
    private void refreshFastTimer() {
        mailHandler.removeCallbacks(fastMailCheck);
        if(fastChecksAvailable()) mailHandler.postDelayed(fastMailCheck,MailAccounts.intervalMinutes(this)*60000L);
    }
    private void registerScreenCheck() {
        if(screenReceiver!=null) return;
        screenReceiver=new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context c, android.content.Intent i) {
                if(android.content.Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                    long now=android.os.SystemClock.elapsedRealtime();
                    if(now-lastScreenCheck>=60000L) { lastScreenCheck=now; MailAccounts.schedule(c,true); }
                }
                refreshFastTimer();
            }
        };
        android.content.IntentFilter filter=new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON);
        filter.addAction(android.content.Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(screenReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenReceiver,filter);
        MailAccounts.prefs(this).registerOnSharedPreferenceChangeListener(mailPrefsListener);
        refreshFastTimer();
    }
    private void unregisterScreenCheck() {
        mailHandler.removeCallbacks(fastMailCheck);
        MailAccounts.prefs(this).unregisterOnSharedPreferenceChangeListener(mailPrefsListener);
        if(screenReceiver!=null) { unregisterReceiver(screenReceiver); screenReceiver=null; }
    }


    private void refresh(boolean force) {
        Set<String> now=new HashSet<>();
        try {
            StatusBarNotification[] all=getActiveNotifications();
            RankingMap map=getCurrentRanking();
            if (all != null) for (StatusBarNotification n:all) {
                String p=n.getPackageName();
                if (p.equals(getPackageName()) || p.startsWith(BadgeSupport.TILE_PREFIX)) continue;
                // Custom tiles have their own notification indicator. Android's launcher badge
                // flag may be false for a mail channel although the message is visible.
                Ranking r=new Ranking();
                boolean launcherBadge=map!=null && map.getRanking(n.getKey(),r) && r.canShowBadge();
                Notification notice=n.getNotification();
                boolean message=notice!=null && (Notification.CATEGORY_EMAIL.equals(notice.category) || Notification.CATEGORY_MESSAGE.equals(notice.category));
                boolean ordinary=notice!=null && !n.isOngoing() && (notice.flags & Notification.FLAG_FOREGROUND_SERVICE)==0;
                if (launcherBadge || ordinary || message) now.add(p);
            }
        } catch (RuntimeException e) { now.clear(); }
        BadgeSupport.publish(this,now,force);
    }
    @Override public void onListenerConnected() { refresh(true); registerScreenCheck(); MailAccounts.schedule(this,true); }
    @Override public void onNotificationPosted(StatusBarNotification n,RankingMap r) { refresh(false); }
    @Override public void onNotificationRemoved(StatusBarNotification n,RankingMap r) { refresh(false); }
    @Override public void onNotificationRankingUpdate(RankingMap r) { refresh(false); }
    @Override public void onListenerDisconnected() { unregisterScreenCheck(); BadgeSupport.publish(this,Collections.emptySet(),true); }
    @Override public void onDestroy() { unregisterScreenCheck(); super.onDestroy(); }
}
