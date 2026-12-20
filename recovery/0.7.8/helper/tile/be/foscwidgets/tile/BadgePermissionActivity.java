package be.foscwidgets.tile;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

public final class BadgePermissionActivity extends Activity {
    @Override protected void onCreate(Bundle b){super.onCreate(b);if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},77);}else complete();}
    private void complete(){BadgeReceiver.update(this,getIntent().getBooleanExtra("show",false));finish();}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grant){super.onRequestPermissionsResult(code,p,grant);if(code==77)complete();}
}
