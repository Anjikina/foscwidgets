package be.foscwidgets.badgetest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Bundle;
public final class Notifier extends Activity {
  @Override public void onCreate(Bundle s){
    super.onCreate(s); NotificationManager m=getSystemService(NotificationManager.class);
    if("clear".equals(getIntent().getStringExtra("action"))) m.cancel(7);
    else {
      NotificationChannel c=new NotificationChannel("email_no_badge","Mail with native badge disabled",NotificationManager.IMPORTANCE_DEFAULT);
      c.setShowBadge(false);m.createNotificationChannel(c);
      if(m.getNotificationChannel("email_no_badge").canShowBadge())throw new AssertionError("Expected native badge disabled");
      m.notify(8,new Notification.Builder(this,"email_no_badge").setSmallIcon(android.R.drawable.ic_dialog_info).setOngoing(true).setContentTitle("Background status").build());
      m.notify(7,new Notification.Builder(this,"email_no_badge").setSmallIcon(android.R.drawable.ic_dialog_email).setCategory(Notification.CATEGORY_EMAIL).setContentTitle("Test e-mail").setContentText("No personal data").build());
    }
    finish();
  }
}
