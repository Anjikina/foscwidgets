package be.foscwidgets;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.json.JSONObject;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Only retains package names of active, badge-eligible notifications, never message contents. */
public class NotificationDots extends NotificationListenerService {
    private static volatile Set<String> packages=Collections.emptySet();
    private android.content.BroadcastReceiver screenReceiver;
    private long lastScreenCheck;
    private void registerScreenCheck() {
        if(screenReceiver!=null) return;
        screenReceiver=new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context c, android.content.Intent i) {
                long now=android.os.SystemClock.elapsedRealtime();
                if(now-lastScreenCheck>=60000L) { lastScreenCheck=now; MailAccounts.schedule(c,true); }
            }
        };
        android.content.IntentFilter filter=new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(screenReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenReceiver,filter);
    }
    private void unregisterScreenCheck() { if(screenReceiver!=null) { unregisterReceiver(screenReceiver); screenReceiver=null; } }

    static ComponentName component(Context context) {
        return new ComponentName(context,NotificationDots.class);
    }
    static boolean hasAccess(Context context) {
        if(Build.VERSION.SDK_INT>=27) {
            NotificationManager manager=context.getSystemService(NotificationManager.class);
            return manager!=null && manager.isNotificationListenerAccessGranted(component(context));
        }
        String enabled=Settings.Secure.getString(context.getContentResolver(),"enabled_notification_listeners");
        if(enabled!=null) for(String name:enabled.split(":")) {
            if(component(context).equals(ComponentName.unflattenFromString(name))) return true;
        }
        return false;
    }
    static Set<String> activePackages() { return packages; }
    static boolean hasDot(JSONObject item,Set<String> active) {
        if(!"app".equals(item.optString("type"))) return false;
        ComponentName target=ComponentName.unflattenFromString(item.optString("value"));
        return target!=null && active.contains(target.getPackageName());
    }
    static void clearIfDisabled(Context context) {
        if(!hasAccess(context)) publish(context,Collections.emptySet(),true);
    }
    private static void publish(Context context,Set<String> current,boolean force) {
        if(!force && packages.equals(current)) return;
        packages=Collections.unmodifiableSet(new HashSet<>(current));
        for(int id:WidgetProvider.allIds(context)) WidgetProvider.update(context,id);
    }
    private void refresh(boolean force) {
        Set<String> current=new HashSet<>();
        try {
            StatusBarNotification[] active=getActiveNotifications();
            RankingMap rankings=getCurrentRanking();
            if(active!=null && rankings!=null) for(StatusBarNotification notification:active) {
                Ranking rank=new Ranking();
                if(rankings.getRanking(notification.getKey(),rank) && rank.canShowBadge()) {
                    current.add(notification.getPackageName());
                }
            }
        } catch(SecurityException ignored) {
            current.clear();
        }
        publish(this,current,force);
    }
    @Override public void onListenerConnected() { refresh(true); registerScreenCheck(); MailAccounts.schedule(this,true); }
    @Override public void onNotificationPosted(StatusBarNotification notification,RankingMap ranking) { refresh(false); }
    @Override public void onNotificationRemoved(StatusBarNotification notification,RankingMap ranking) { refresh(false); }
    @Override public void onNotificationRankingUpdate(RankingMap ranking) { refresh(false); }
    @Override public void onListenerDisconnected() { unregisterScreenCheck(); publish(this,Collections.emptySet(),true); }
    @Override public void onDestroy() { unregisterScreenCheck(); super.onDestroy(); }
}
