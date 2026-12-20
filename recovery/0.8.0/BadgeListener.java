package be.foscwidgets;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashSet;
import java.util.Collections;
import java.util.Set;

public final class BadgeListener extends NotificationListenerService {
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
    @Override public void onListenerConnected() { refresh(true); }
    @Override public void onNotificationPosted(StatusBarNotification n,RankingMap r) { refresh(false); }
    @Override public void onNotificationRemoved(StatusBarNotification n,RankingMap r) { refresh(false); }
    @Override public void onNotificationRankingUpdate(RankingMap r) { refresh(false); }
    @Override public void onListenerDisconnected() { BadgeSupport.publish(this,Collections.emptySet(),true); }
}
