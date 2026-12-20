package be.foscwidgets.badgetest;
import android.app.Instrumentation;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.widget.RemoteViews;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.view.View;
import java.lang.reflect.Field;
import android.os.Bundle;
import java.io.File;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import org.json.JSONObject;
import org.json.JSONArray;
public final class Probe extends Instrumentation {
  @Override public void onCreate(Bundle b) { super.onCreate(b); start(); }
  static Method method(Class<?> cls,String name,Class<?>... types) throws Exception { Method m=cls.getDeclaredMethod(name,types);m.setAccessible(true);return m; }
  @Override public void onStart() {
    Bundle result=new Bundle();
    try {
      Context c=getTargetContext(); ClassLoader cl=c.getClassLoader();
      JSONObject group=new JSONObject().put("title","Test Berichten").put("openAsGroup",true).put("items",new JSONArray().put(new JSONObject().put("type","app").put("id","a").put("value","be.foscwidgets.badgetest/.Notifier").put("label","Testmeldingen").put("originalAppIcon",true)).put(new JSONObject().put("type","app").put("id","b").put("value","com.android.settings/.Settings").put("label","Instellingen").put("originalAppIcon",true)));
      Class<?> badge=cl.loadClass("be.foscwidgets.BadgeSupport");
      // Test independent badge source without connecting to any real mailbox.
      Class<?> mail=cl.loadClass("be.foscwidgets.MailAccounts");
      Method addMail=method(mail,"add",Context.class,JSONObject.class);
      Method newMail=method(mail,"account",String.class,String.class);
      Method record=method(mail,"record",Context.class,JSONObject.class);
      Method remove=method(mail,"change",Context.class,String.class,Boolean.class);
      Method combined=method(badge,"combinedPackages",Context.class,Set.class);
      JSONObject mock=(JSONObject)newMail.invoke(null,"Telenet","test@example.invalid");
      mock.put("count",3);
      addMail.invoke(null,c,mock);
      try {
        Set<?> unread=(Set<?>)combined.invoke(null,c,Collections.singleton("com.whatsapp"));
        if(!unread.contains("com.samsung.android.email.provider") || !unread.contains("com.whatsapp"))throw new AssertionError("Independent email or ordinary app dot missing");
        mock.put("count",0);
        record.invoke(null,c,mock);
        java.util.HashSet<String> notifications=new java.util.HashSet<>(java.util.Arrays.asList("com.samsung.android.email.provider","com.whatsapp"));
        Set<?> clear=(Set<?>)combined.invoke(null,c,notifications);
        if(clear.contains("com.samsung.android.email.provider") || !clear.contains("com.whatsapp"))throw new AssertionError("Read email not cleared or notification regression");
        Method interval=method(mail,"backgroundIntervalMillis",int.class);
        if(!Long.valueOf(900000L).equals(interval.invoke(null,1)) || !Long.valueOf(1800000L).equals(interval.invoke(null,30)))throw new AssertionError("Incorrect scheduling interval");
      } finally { remove.invoke(null,c,mock.getString("id"),null); }
      c.getPackageManager().getActivityInfo(new android.content.ComponentName(c,"be.foscwidgets.MailActivity"),0);
      android.content.pm.ServiceInfo job=c.getPackageManager().getServiceInfo(new android.content.ComponentName(c,"be.foscwidgets.MailCheckJob"),0);
      if(!"android.permission.BIND_JOB_SERVICE".equals(job.permission))throw new AssertionError("Missing job permission");
      if(c.checkSelfPermission("android.permission.INTERNET")!=android.content.pm.PackageManager.PERMISSION_GRANTED)throw new AssertionError("No internet permission");
      result.putString("mail","PASS: independent email source, clear, other apps, interval and manifest");
      Method has=method(badge,"hasItem",JSONObject.class,JSONObject.class,Set.class);
      JSONObject cover=new JSONObject().put("type","folder");
      if(!Boolean.TRUE.equals(has.invoke(null,cover,group,Collections.singleton("be.foscwidgets.badgetest"))))throw new AssertionError("Group misses first app");
      if(!Boolean.TRUE.equals(has.invoke(null,cover,group,Collections.singleton("com.android.settings"))))throw new AssertionError("Group misses second app");
      if(!Boolean.FALSE.equals(has.invoke(null,cover,group,Collections.emptySet())))throw new AssertionError("Group does not clear");
      Class<?> store=cl.loadClass("be.foscwidgets.Store");
      Method save=method(store,"save",Context.class,int.class,JSONObject.class);
      Class<?> tiles=cl.loadClass("be.foscwidgets.TileApps");
      Method create=method(tiles,"create",Context.class,int.class);
      JSONObject mailTile=new JSONObject().put("title","Test E-mail").put("openAsGroup",false).put("items",new JSONArray().put(group.getJSONArray("items").getJSONObject(0)));
      save.invoke(null,c,4243,mailTile);
      File leaf=(File)create.invoke(null,c,4243);
      JSONObject parent=new JSONObject().put("title","Test bovenliggend").put("openAsGroup",true).put("items",new JSONArray().put(new JSONObject().put("type","app").put("id","nested").put("value","be.foscwidgets.tile.t0000004243/be.foscwidgets.tile.TileActivity").put("label","Test groep").put("originalAppIcon",true)).put(new JSONObject().put("type","app").put("id","other").put("value","com.android.settings/.Settings").put("label","Instellingen").put("originalAppIcon",true)));
      save.invoke(null,c,4242,parent);
      File apk=(File)create.invoke(null,c,4242);
      Method expand=method(badge,"expandPackages",Context.class,Set.class);
      Set<?> active=(Set<?>)expand.invoke(null,c,Collections.singleton("be.foscwidgets.badgetest"));
      if(!active.contains("be.foscwidgets.tile.t0000004243") || !active.contains("be.foscwidgets.tile.t0000004242"))throw new AssertionError("Nested tiles missing: "+active);
      if(!((Set<?>)expand.invoke(null,c,Collections.emptySet())).isEmpty())throw new AssertionError("Nested dots not cleared");
      Field activeField=badge.getDeclaredField("active");activeField.setAccessible(true);activeField.set(null,active);
      Method render=method(cl.loadClass("be.foscwidgets.WidgetProvider"),"render",Context.class,int.class);
      RemoteViews single=(RemoteViews)render.invoke(null,c,4243);
      RemoteViews grouped=(RemoteViews)render.invoke(null,c,4242);
      final Throwable[] error={null};
      runOnMainSync(()->{try {
        int iconId=c.getResources().getIdentifier("icon","id",c.getPackageName());
        int badgeId=c.getResources().getIdentifier("notification_dot","id",c.getPackageName());
        View a=single.apply(c,new FrameLayout(c));View b=grouped.apply(c,new FrameLayout(c));
        for(View v:new View[]{a,b}) {
          ImageView icon=(ImageView)v.findViewById(iconId);
          if(icon==null || icon.getVisibility()!=View.VISIBLE || !(icon.getDrawable() instanceof BitmapDrawable))throw new AssertionError("Missing icon bitmap");
          Bitmap displayed=((BitmapDrawable)icon.getDrawable()).getBitmap();
          int x=Math.round(displayed.getWidth()*(1-.095f*1.35f));int y=Math.round(displayed.getHeight()*.095f*1.35f);
          if(displayed.getPixel(x,y)!=0xffa80000)throw new AssertionError("Missing matching #A80000 icon-anchored dot at "+x+","+y);
          if(v.findViewById(badgeId).getVisibility()!=View.GONE)throw new AssertionError("Old cell-corner dot still visible");
        }
        // With identical 128px icon bounds the pixel masks must be exactly the same.
        Method decor=method(badge,"decorateWidgetIcon",Context.class,RemoteViews.class,Bitmap.class,JSONObject.class,JSONObject.class);
        int layout=c.getResources().getIdentifier("cell","layout",c.getPackageName());
        Bitmap blank=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888);
        Bitmap x=(Bitmap)decor.invoke(null,c,new RemoteViews(c.getPackageName(),layout),blank,group.getJSONArray("items").getJSONObject(0),mailTile);
        Bitmap y=(Bitmap)decor.invoke(null,c,new RemoteViews(c.getPackageName(),layout),blank,cover,group);
        if(!x.sameAs(y))throw new AssertionError("Single and group badge geometry differs");
      }catch(Throwable e){error[0]=e;}});
      if(error[0]!=null)throw new AssertionError("Widget badge geometry failed",error[0]);
      result.putString("geometry","PASS: single and group badges share identical #A80000 bitmap geometry; old overlay hidden");
      result.putString("leaf",leaf.getAbsolutePath());result.putString("apk",apk.getAbsolutePath());result.putString("result","OK");finish(Activity.RESULT_OK,result);
    } catch(Throwable ex){ result.putString("error",android.util.Log.getStackTraceString(ex));finish(Activity.RESULT_CANCELED,result); }
  }
}
