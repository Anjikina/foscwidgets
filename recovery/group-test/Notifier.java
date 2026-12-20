package be.foscwidgets.badgetest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Bundle;
public final class Notifier extends Activity {
  @Override public void onCreate(Bundle s){super.onCreate(s);NotificationManager m=getSystemService(NotificationManager.class);if("clear".equals(getIntent().getStringExtra("action"))) m.cancel(7);else{NotificationChannel c=new NotificationChannel("group_test","Group test",NotificationManager.IMPORTANCE_DEFAULT);c.setShowBadge(true);m.createNotificationChannel(c);m.notify(7,new Notification.Builder(this,"group_test").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Test").setContentText("No personal data").build());}finish();}
}
