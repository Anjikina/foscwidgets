package be.foscwidgets;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Maintains only package names with badge-eligible notifications; never reads notification bodies. */
public final class BadgeSupport {
    public static final String TILE_PREFIX = "be.foscwidgets.tile.t";
    public static final String TILE_PERMISSION = "be.foscwidgets.permission.UPDATE_BADGE";
    public static final String TILE_RECEIVER = "be.foscwidgets.tile.BadgeReceiver";
    public static final String TILE_SETUP = "be.foscwidgets.tile.BadgePermissionActivity";
    private static volatile Set<String> active = Collections.emptySet();
    public static boolean allowed(Context c) {
        ComponentName service = new ComponentName(c, BadgeListener.class);
        if (Build.VERSION.SDK_INT >= 27) {
            NotificationManager m = c.getSystemService(NotificationManager.class);
            return m != null && m.isNotificationListenerAccessGranted(service);
        }
        String enabled = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (enabled != null) for (String name : enabled.split(":")) if (service.equals(ComponentName.unflattenFromString(name))) return true;
        return false;
    }
    public static void addControls(Activity activity, LinearLayout layout) {
        Button button = new Button(activity);
        button.setText("Meldingsbolletjes instellen");
        button.setOnClickListener(v -> activity.startActivity(new Intent(activity, BadgeSetupActivity.class)));
        layout.addView(button, new LinearLayout.LayoutParams(-1, -2));
        if (!allowed(activity) && !active.isEmpty()) publish(activity, Collections.emptySet(), true);
        else if((allowed(activity) && !raw.isEmpty()) || MailAccounts.active(activity)) publish(activity,raw,true);
        MailAccounts.schedule(activity,true);
    }
    static JSONObject data(Context c, int id) {
        try { return new JSONObject(c.getSharedPreferences("widgets", 0).getString("w" + id, "{}")); }
        catch (Exception e) { return new JSONObject(); }
    }
    static List<Integer> ids(Context c) {
        List<Integer> ids = new ArrayList<>();
        for (String name: c.getSharedPreferences("widgets", 0).getAll().keySet()) {
            if (name.startsWith("w")) try { int id = Integer.parseInt(name.substring(1)); if (id > 0) ids.add(id); } catch (NumberFormatException ignored) { }
        }
        Collections.sort(ids); return ids;
    }
    static boolean hasItem(JSONObject item, JSONObject widget, Set<String> packages) {
        if (item == null) return false;
        String type = item.optString("type");
        if ("folder".equals(type)) return hasWidget(widget, packages);
        if ("app".equals(type)) {
            ComponentName target=ComponentName.unflattenFromString(item.optString("value"));
            return target!=null && packages.contains(target.getPackageName());
        }
        if ("shortcut".equals(type)) {
            try {
                Intent target=Intent.parseUri(item.optString("value"),0);
                ComponentName component=target.getComponent();
                String p=component!=null?component.getPackageName():target.getPackage();
                return p!=null && packages.contains(p);
            } catch (Exception ignored) { return false; }
        }
        if ("group".equals(type)) {
            JSONArray children=item.optJSONArray("widgets");
            if(children!=null) for(int i=0;i<children.length();i++) {
                JSONObject child=children.optJSONObject(i);
                ComponentName provider=child==null?null:ComponentName.unflattenFromString(child.optString("provider"));
                if(provider!=null && packages.contains(provider.getPackageName())) return true;
            }
        }
        return false;
    }
    static boolean hasWidget(JSONObject widget, Set<String> packages) {
        JSONArray a = widget.optJSONArray("items");
        if (a == null) return false;
        for (int i=0; i<a.length(); i++) {
            JSONObject item = a.optJSONObject(i);
            if (item != null && !"folder".equals(item.optString("type")) && hasItem(item, widget, packages)) return true;
        }
        return false;
    }
    static boolean tileHasDot(Context c, int id) { return hasWidget(data(c,id), active); }
    public static void setDot(Context c, RemoteViews cell, JSONObject item, JSONObject widget) {
        int id = c.getResources().getIdentifier("notification_dot", "id", c.getPackageName());
        if (id != 0) cell.setViewVisibility(id, hasItem(item,widget,active) ? View.VISIBLE : View.GONE);
    }
    // The launcher shortcut, individual icon and group cover share one badge geometry.
    private static final float DOT_RADIUS_RATIO=.095f;
    private static final float DOT_CENTER_INSET=1.35f;
    private static final int DOT_COLOR=0xffa80000;
    private static Bitmap draw(Bitmap original, boolean show) {
        if (original == null || !show) return original;
        Bitmap result = original.copy(Bitmap.Config.ARGB_8888, true);
        if (result == null) return original;
        float radius = Math.max(2f, Math.min(result.getWidth(), result.getHeight()) * DOT_RADIUS_RATIO);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(DOT_COLOR);
        new Canvas(result).drawCircle(result.getWidth()-radius*DOT_CENTER_INSET, radius*DOT_CENTER_INSET, radius, paint);
        return result;
    }
    public static Bitmap decorateWidgetIcon(Context c, RemoteViews cell, Bitmap bitmap, JSONObject item, JSONObject widget) {
        Bitmap decorated=draw(bitmap,hasItem(item,widget,active));
        // A visible image gets the exact same icon-anchored badge as the launcher shortcut.
        // For text-only tiles the existing fixed corner badge is retained.
        if(decorated!=null && decorated!=bitmap) {
            int id=c.getResources().getIdentifier("notification_dot","id",c.getPackageName());
            if(id!=0) cell.setViewVisibility(id,View.GONE);
        }
        return decorated;
    }
    public static Bitmap decorateShortcut(Bitmap bitmap, Context c, int id) { return draw(bitmap, tileHasDot(c,id)); }
    public static Bitmap decorateItem(Bitmap bitmap, JSONObject item, JSONObject widget) { return draw(bitmap, hasItem(item,widget,active)); }
    static String tilePackage(JSONObject o) {
        String p = o.optString("tileApp");
        return p.matches("be\\.foscwidgets\\.tile\\.t[0-9]{10}") ? p : "";
    }
    static boolean installed(Context c, String pkg) {
        if (pkg.isEmpty()) return false;
        try { c.getPackageManager().getPackageInfo(pkg, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }
    static boolean upgraded(Context c, String pkg) {
        try { c.getPackageManager().getActivityInfo(new ComponentName(pkg, TILE_SETUP), 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }
    static void send(Context c, String pkg, boolean show) {
        if (!installed(c,pkg) || !upgraded(c,pkg)) return;
        try { c.sendBroadcast(new Intent("be.foscwidgets.UPDATE_BADGE").setComponent(new ComponentName(pkg,TILE_RECEIVER)).putExtra("show", show)); }
        catch (RuntimeException e) { android.util.Log.w("FoscDots", "Badge update unavailable", e); }
    }
    /** Propagate real notifications through locally generated tile aliases, including nested groups.
     * Computing the least fixed point from real packages also clears cycles safely. */
    static Set<String> expandPackages(Context c, Set<String> real) {
        Set<String> expanded=new HashSet<>(real);
        List<JSONObject> widgets=new ArrayList<>();
        for(int id:ids(c)) {
            JSONObject o=data(c,id);
            if(!tilePackage(o).isEmpty()) widgets.add(o);
        }
        boolean changed;
        do {
            changed=false;
            for(JSONObject o:widgets) {
                String alias=tilePackage(o);
                if(!expanded.contains(alias) && hasWidget(o,expanded)) changed |= expanded.add(alias);
            }
        } while(changed);
        return expanded;
    }
    private static volatile Set<String> raw=Collections.emptySet();
    static synchronized void refreshMail(Context c) { publish(c,raw,true); }
    static Set<String> combinedPackages(Context c,Set<String> notifications) {
        Set<String> base=new HashSet<>(notifications);
        if(MailAccounts.active(c)) {
            base.remove(MailAccounts.SAMSUNG_EMAIL);
            if(MailAccounts.unread(c)) base.add(MailAccounts.SAMSUNG_EMAIL);
        }
        return expandPackages(c,base);
    }
    static synchronized void publish(Context context, Set<String> now, boolean force) {
        Context c=context.getApplicationContext();
        raw=Collections.unmodifiableSet(new HashSet<>(now));
        now=combinedPackages(c,raw);
        Set<String> old=active;
        if (!force && old.equals(now)) return;
        active=Collections.unmodifiableSet(new HashSet<>(now));
        Method update = null;
        try { update=Class.forName("be.foscwidgets.WidgetProvider").getDeclaredMethod("update",Context.class,int.class); update.setAccessible(true); }
        catch (Exception e) { android.util.Log.e("FoscDots", "Widget refresh unavailable", e); }
        for (int id: ids(c)) {
            JSONObject o=data(c,id);
            if (update != null) try { update.invoke(null,c,id); } catch (Exception e) { android.util.Log.w("FoscDots", "Widget refresh failed",e); }
            String pkg=tilePackage(o);
            if (!pkg.isEmpty()) send(c,pkg,hasWidget(o,now));
        }
    }
}
