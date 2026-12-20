package be.foscwidgets.tile;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

public final class BadgeReceiver extends BroadcastReceiver {
    static final String CHANNEL="foscwidgets_tile_badge";
    static final int ID=7708;
    static void update(Context c, boolean show) {
        NotificationManager m=c.getSystemService(NotificationManager.class);if(m==null)return;
        if(!show){m.cancel(ID);return;}
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Meldingsbolletjes",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(true);channel.setSound(null,null);channel.enableVibration(false);m.createNotificationChannel(channel);
        Intent open=c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        Notification.Builder b=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Nieuwe melding").setContentText("Tik om je apptegel te openen").setOnlyAlertOnce(true).setShowWhen(false).setVisibility(Notification.VISIBILITY_SECRET).setNumber(1);
        if(open!=null)b.setContentIntent(PendingIntent.getActivity(c,ID,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        try{m.notify(ID,b.build());}catch(SecurityException ignored){}
    }
    @Override public void onReceive(Context c,Intent i){if("be.foscwidgets.UPDATE_BADGE".equals(i.getAction()))update(c,i.getBooleanExtra("show",false));}
}
