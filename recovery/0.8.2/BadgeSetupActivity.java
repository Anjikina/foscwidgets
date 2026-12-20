package be.foscwidgets;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;

public final class BadgeSetupActivity extends Activity {
    private LinearLayout page;
    private void line(String s) { TextView t=new TextView(this); t.setText(s); t.setTextSize(16); t.setPadding(0,8,0,8); page.addView(t); }
    private void button(String s,Runnable run) { Button b=new Button(this);b.setText(s);b.setOnClickListener(v->run.run());page.addView(b); }
    @Override protected void onResume() { super.onResume(); show(); }
    private void show() {
        ScrollView scroll=new ScrollView(this);page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(28,48,28,28);scroll.addView(page);setContentView(scroll);
        line("Meldingsbolletjes · donkerrood #A80000");
        line(BadgeSupport.allowed(this)?"Meldingstoegang is ingeschakeld.":"Geef foscwidgets meldingstoegang om te zien welke apps een actieve melding hebben. Berichtinhoud wordt niet gelezen, opgeslagen of verzonden.");
        button("E-mailbolletjes zonder Samsung Email-meldingen",()->startActivity(new Intent(this,MailActivity.class)));
        button("Meldingstoegang beheren",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        if(BadgeSupport.allowed(this)) button("Meldingen verversen",()->NotificationListenerService.requestRebind(new ComponentName(this,BadgeListener.class)));
        line("Widgets en vastgemaakte snelkoppelingen tonen een donkerrood bolletje. Afzonderlijke appiconen gebruiken Samsung-app-pictogrambadges. Zet deze op Stip en kies #A80000 via Theme Park indien ondersteund.");
        button("Bestaande appiconen bijwerken",()->startActivity(new Intent().setClassName(this,"be.foscwidgets.TileBatchActivity")));
        for(int id:BadgeSupport.ids(this)) {
            JSONObject o=BadgeSupport.data(this,id);String pkg=BadgeSupport.tilePackage(o);if(!BadgeSupport.installed(this,pkg)) continue;
            String name=o.optString("title","Apptegel");if(name.isEmpty())name="Apptegel "+id;
            if(!BadgeSupport.upgraded(this,pkg)) { line(name+" · eerst bijwerken");continue; }
            boolean enabled=Build.VERSION.SDK_INT<33 || getPackageManager().checkPermission(Manifest.permission.POST_NOTIFICATIONS,pkg)==PackageManager.PERMISSION_GRANTED;
            if(enabled) { boolean dot=BadgeSupport.tileHasDot(this,id);line(name+" · meldingen toegestaan · "+(dot?"bolletje actief":"geen actieve melding"));BadgeSupport.send(this,pkg,dot); }
            else button(name+" · meldingen toestaan",()->startActivity(new Intent().setComponent(new ComponentName(pkg,BadgeSupport.TILE_SETUP)).putExtra("show",BadgeSupport.tileHasDot(this,id))));
        }
        button("Klaar",this::finish);
    }
}
