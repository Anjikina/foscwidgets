package be.foscwidgets.badgetest;
import android.app.Instrumentation;
import android.app.Activity;
import android.content.Context;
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
      result.putString("leaf",leaf.getAbsolutePath());result.putString("apk",apk.getAbsolutePath());result.putString("result","OK");finish(Activity.RESULT_OK,result);
    } catch(Throwable ex){ result.putString("error",android.util.Log.getStackTraceString(ex));finish(Activity.RESULT_CANCELED,result); }
  }
}
