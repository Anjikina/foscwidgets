package be.foscwidgets;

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
            if (all != null && map != null) for (StatusBarNotification n:all) {
                String p=n.getPackageName();
                if (p.equals(getPackageName()) || p.startsWith(BadgeSupport.TILE_PREFIX)) continue;
                Ranking r=new Ranking();
                if (map.getRanking(n.getKey(),r) && r.canShowBadge()) now.add(p);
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
