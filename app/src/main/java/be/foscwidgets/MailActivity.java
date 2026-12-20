package be.foscwidgets;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.util.Patterns;
import android.view.WindowManager;
import android.widget.*;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import org.json.*;
import java.util.concurrent.*;
import java.security.MessageDigest;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/** All sign-in actions occur on the user's own device. */
public class MailActivity extends Activity {
    private static final int GOOGLE_AUTH=1301;
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(android.os.Looper.getMainLooper());
    private Future<?> task;
    private int generation=0;
    private boolean listing=true;
    private String googleEmail="";
    private LinearLayout page;
    private String displayedRevision="";
    private final Runnable redraw=new Runnable() {
        public void run() { if(listing && !isFinishing() && !displayedRevision.equals(MailAccounts.revision(MailActivity.this))) render(); handler.postDelayed(this,5000L); }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(state!=null) {
            googleEmail=state.getString("googleEmail","");
            generation=state.getInt("generation",0);
        }
        if(googleEmail.isEmpty()) showList(); else busy("Gmail koppelen");
    }
    @Override protected void onResume() { super.onResume(); handler.removeCallbacks(redraw); handler.postDelayed(redraw,5000L); }
    @Override protected void onPause() { handler.removeCallbacks(redraw); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("googleEmail",googleEmail); state.putInt("generation",generation);
        super.onSaveInstanceState(state);
    }
    private void stop() { generation++; if(task!=null) task.cancel(true); task=null; googleEmail=""; }
    private void showList() { stop(); listing=true; render(); }
    private void render() {
        displayedRevision=MailAccounts.revision(this);
        page=Ui.page(this,"E-mailbolletjes");
        Ui.text(this,page,"Onafhankelijk van Samsung Email",20);
        Ui.text(this,page,"Koppel je mailboxen eenmaal. Bij ongelezen berichten in minstens één geactiveerde Inbox verschijnt het rode bolletje op alle Samsung Email-tegels van foscwidgets. Je Samsung Email-meldingen mogen dan volledig uit. Andere apptegels gebruiken nog steeds Android-meldingen.",15);
        Ui.text(this,page,MailAccounts.active(this)?"Rechtstreekse e-mailcontrole actief":"Nog geen actieve mailbox. De Samsung Email-tegels gebruiken Android-meldingen.",16);
        Ui.text(this,page,"Controle-interval",20);
        int minutes=MailAccounts.intervalMinutes(this);
        Ui.button(this,page,"Elke "+MailAccounts.intervalLabel(minutes)+" wijzigen",v -> chooseInterval());
        if(minutes<15) Ui.text(this,page,NotificationDots.hasAccess(this)
            ?"Snelle controle wanneer het scherm aanstaat. Met scherm uit is de geplande controle 15 minuten. Android kan controles uitstellen."
            :"Snelle controle vereist de meldingstoegang van foscwidgets (niet de meldingen van Samsung Email). Zonder die toegang plant Android elke 15 minuten een controle.",14);
        Ui.button(this,page,"Nu controleren",v -> {
            MailAccounts.schedule(this,true);
            Ui.toast(this,"Controle aangevraagd. De status wordt bijgewerkt zodra Android de controle uitvoert.");
        });
        Ui.text(this,page,"Je mailboxen",20);
        try {
            JSONArray accounts=MailAccounts.read(this);
            if(accounts.length()==0) Ui.text(this,page,"Voeg de e-mailaccounts toe die je in Samsung Email gebruikt.",15);
            for(int i=0;i<accounts.length();i++) {
                JSONObject a=accounts.getJSONObject(i);
                String id=a.getString("id"), provider=a.getString("provider"), address=a.getString("address");
                boolean enabled=a.optBoolean("enabled",true);
                int count=a.optInt("count",-1);
                long last=a.optLong("last",0);
                String status=!enabled?"Uitgeschakeld":count<0?"Nog niet gecontroleerd":count+" ongelezen";
                if(last>0) status+=" · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(last));
                if(enabled && !a.optString("error").isEmpty()) status+="\n"+a.optString("error")+" Laatste bekende aantal blijft behouden.";
                Ui.text(this,page,provider+" · "+address+"\n"+status,16);
                Ui.button(this,page,enabled?"Niet meer meetellen":"Opnieuw meetellen",v -> change(id,!enabled));
                Ui.button(this,page,"Account verwijderen",v -> new AlertDialog.Builder(this).setTitle("Account verwijderen?")
                    .setMessage("Alle lokaal opgeslagen gegevens van dit account worden verwijderd. Samsung Email blijft ongewijzigd.")
                    .setNegativeButton("Annuleren",null).setPositiveButton("Verwijderen",(d,w) -> change(id,null)).show());
            }
        } catch(Exception e) { Ui.text(this,page,"De beveiligde accountopslag is niet beschikbaar. De opgeslagen accounts zijn niet gewist.",16); }
        Ui.text(this,page,"Account toevoegen",20);
        Ui.button(this,page,"Telenet",v -> telenet());
        Ui.button(this,page,"Gmail",v -> gmail());
        Ui.button(this,page,"Microsoft 365 / Outlook",v -> microsoft());
        Ui.text(this,page,"Android kan geplande controles uitstellen om de batterij te sparen. Bij openen van foscwidgets, Samsung Email via de tegel of aanzetten van het scherm wordt een extra controle aangevraagd. Tik op Nu controleren voor een extra controle. De app downloadt geen berichten en plaatst geen statusbalkmeldingen.",14);
        Ui.button(this,page,"Terug",v -> finish());
    }
    private void chooseInterval() {
        final int[] options=MailAccounts.INTERVAL_OPTIONS;
        String[] labels=new String[options.length];
        int selected=0;
        for(int i=0;i<options.length;i++) {
            labels[i]=MailAccounts.intervalLabel(options[i])+(options[i]<15?" (scherm aan)":"");
            if(options[i]==MailAccounts.intervalMinutes(this)) selected=i;
        }
        new AlertDialog.Builder(this).setTitle("Controle-interval")
            .setSingleChoiceItems(labels,selected,(dialog,index) -> {
                MailAccounts.setIntervalMinutes(this,options[index]);
                dialog.dismiss();
                render();
            }).setNegativeButton("Annuleren",null).show();
    }
    private void change(String id, Boolean enabled) {
        try {
            MailAccounts.change(this,id,enabled);
            MailAccounts.updateWidgets(this); MailAccounts.schedule(this,true); render();
        } catch(Exception e) { Ui.toast(this,"Wijziging kon niet worden opgeslagen."); }
    }
    private void setup(String title) { stop(); listing=false; page=Ui.page(this,title); }
    private EditText email(LinearLayout p) {
        EditText e=Ui.input(this,p,"E-mailadres","");
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        e.setAutofillHints(android.view.View.AUTOFILL_HINT_EMAIL_ADDRESS);
        return e;
    }
    private boolean validEmail(String address) {
        if(!Patterns.EMAIL_ADDRESS.matcher(address).matches()) { Ui.toast(this,"Vul een geldig e-mailadres in."); return false; }
        return true;
    }
    private void busy(String title) {
        listing=false; page=Ui.page(this,title);
        Ui.text(this,page,"Verbinding testen…",18);
        Ui.button(this,page,"Annuleren",v -> showList());
    }
    private void failure(int gen,String message) {
        runOnUiThread(() -> {
            if(gen!=generation || isFinishing() || isDestroyed()) return;
            showList();
            new AlertDialog.Builder(this).setTitle("Koppelen niet gelukt").setMessage(message).setPositiveButton("OK",null).show();
        });
    }
    private void success(int gen,JSONObject account) {
        runOnUiThread(() -> {
            if(gen!=generation || isFinishing() || isDestroyed()) return;
            try {
                MailAccounts.add(this,account);
                MailAccounts.updateWidgets(this); MailAccounts.schedule(this,true); showList();
                Ui.toast(this,"Mailbox gekoppeld.");
            } catch(Exception e) { failure(gen,"Account kon niet veilig worden opgeslagen."); }
        });
    }
    private void telenet() {
        setup("Telenet koppelen");
        Ui.text(this,page,"De app vraagt alleen het aantal ongelezen berichten in INBOX op bij imap.telenet.be via TLS (poort 993). Het wachtwoord wordt versleuteld bewaard op dit toestel, niet verzonden naar foscwidgets of GitHub.",15);
        EditText address=email(page), password=Ui.input(this,page,"E-mailwachtwoord","");
        password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setAutofillHints(android.view.View.AUTOFILL_HINT_PASSWORD);
        Ui.button(this,page,"Test en koppel",v -> {
            String name=address.getText().toString().trim(), secret=password.getText().toString();
            if(!validEmail(name) || secret.isEmpty()) { if(secret.isEmpty()) Ui.toast(this,"Vul het wachtwoord in."); return; }
            password.setText(""); busy("Telenet koppelen"); final int gen=generation;
            task=executor.submit(() -> {
                try {
                    JSONObject a=MailAccounts.account(MailAccounts.TELENET,name).put("password",secret);
                    MailProtocol.refresh(this,a); success(gen,a);
                } catch(Exception e) { failure(gen,"Controleer het e-mailadres, e-mailwachtwoord en de internetverbinding."); }
            });
        });
        Ui.button(this,page,"Annuleren",v -> showList());
    }
    private String signingSha1() {
        if(android.os.Build.VERSION.SDK_INT<28) return "Bekijk de SHA-1 met apksigner op je pc.";
        try {
            android.content.pm.PackageInfo info=getPackageManager().getPackageInfo(getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
            byte[] digest=MessageDigest.getInstance("SHA-1").digest(info.signingInfo.getApkContentsSigners()[0].toByteArray());
            StringBuilder b=new StringBuilder();
            for(byte n:digest) { if(b.length()>0) b.append(':'); b.append(String.format(Locale.ROOT,"%02X",n&255)); }
            return b.toString();
        } catch(Exception e) { return "Niet beschikbaar"; }
    }
    private void gmail() {
        setup("Gmail koppelen");
        Ui.text(this,page,"Gebruik een Google-account dat al op dit Android-toestel staat. Google vraagt toestemming voor het lezen van Gmail-metagegevens. foscwidgets vraagt alleen het ongelezen aantal van Inbox op.",15);
        Ui.text(this,page,"Eenmalige ontwikkelaarsregistratie: activeer Gmail API in Google Cloud, registreer een Android OAuth-client voor "+getPackageName()+" met de SHA-1 van deze app en voeg je account toe als testgebruiker indien nodig.",15);
        final String sha=signingSha1();
        Ui.text(this,page,"SHA-1: "+sha,14);
        Ui.button(this,page,"SHA-1 kopiëren",v -> {
            android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);
            if(cm!=null) cm.setPrimaryClip(ClipData.newPlainText("SHA-1",sha));
        });
        EditText address=email(page);
        Ui.button(this,page,"Koppelen via Google",v -> {
            String name=address.getText().toString().trim(); if(!validEmail(name)) return;
            googleEmail=name; int gen=generation; busy("Gmail koppelen");
            Identity.getAuthorizationClient(this).authorize(MailProtocol.gmailRequest(name))
                .addOnSuccessListener(this,result -> {
                    if(gen!=generation) return;
                    if(result.hasResolution()) {
                        try { startIntentSenderForResult(result.getPendingIntent().getIntentSender(),GOOGLE_AUTH,null,0,0,0); }
                        catch(Exception e) { failure(gen,"Google-toestemming kon niet geopend worden."); }
                    } else finishGoogle(result,name,gen);
                }).addOnFailureListener(this,e -> failure(gen,"Google-koppeling mislukt. Controleer het Google-account, de Gmail API en de Android OAuth-registratie."));
        });
        Ui.button(this,page,"Annuleren",v -> showList());
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=GOOGLE_AUTH) return;
        if(googleEmail.isEmpty()) return;
        if(result!=RESULT_OK || data==null) { showList(); return; }
        try { finishGoogle(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data),googleEmail,generation); }
        catch(Exception e) { failure(generation,"Google heeft geen toegang verleend. Controleer de accountregistratie."); }
    }
    private void finishGoogle(AuthorizationResult auth,String name,int gen) {
        busy("Gmail koppelen");
        task=executor.submit(() -> {
            try {
                JSONObject a=MailAccounts.account(MailAccounts.GMAIL,name)
                        .put("count",MailProtocol.gmailCount(name,auth.getAccessToken()))
                        .put("last",System.currentTimeMillis());
                success(gen,a);
            } catch(Exception e) { failure(gen,"Gmail-controle mislukt. Controleer het juiste Google-account en de Gmail API-toegang."); }
        });
    }
    private void microsoft() {
        setup("Microsoft 365 koppelen");
        Ui.text(this,page,"Microsoft vereist een eigen Entra-appregistratie: openbare client (Allow public client flows = Yes), gedelegeerde Microsoft Graph-rechten Mail.ReadBasic en User.Read. Het accounttype moet overeenkomen met jouw Microsoft-account. Gebruik de Application (client) ID, geen geheim of wachtwoord.",15);
        EditText client=Ui.input(this,page,"Application (client) ID","");
        Ui.button(this,page,"Koppelen via Microsoft",v -> {
            String id=client.getText().toString().trim();
            try { UUID parsed=UUID.fromString(id); if(!parsed.toString().equalsIgnoreCase(id)) throw new IllegalArgumentException(); }
            catch(Exception e) { Ui.toast(this,"Vul de geldige Application (client) ID in."); return; }
            busy("Microsoft 365 koppelen"); int gen=generation;
            task=executor.submit(() -> {
                try {
                    JSONObject device=MailProtocol.deviceCode(id);
                    final String userCode=device.getString("user_code"), code=device.getString("device_code");
                    long until=System.currentTimeMillis()+1000L*device.getLong("expires_in");
                    long interval=1000L*Math.max(5,device.optInt("interval",5));
                    runOnUiThread(() -> {
                        if(gen!=generation || isFinishing() || isDestroyed()) return;
                        page=Ui.page(this,"Microsoft aanmelden");
                        Ui.text(this,page,"Open de officiële Microsoft-aanmeldpagina en vul deze zelf aangevraagde code in. Kies de mailbox die je wilt koppelen en bevestig de toestemmingen.",16);
                        Ui.text(this,page,userCode,28);
                        Ui.button(this,page,"Open microsoft.com/devicelogin",w -> {
                            try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://microsoft.com/devicelogin"))); }
                            catch(ActivityNotFoundException e) { Ui.toast(this,"Open microsoft.com/devicelogin in je browser."); }
                        });
                        Ui.text(this,page,"Wacht op toestemming…",16);
                        Ui.button(this,page,"Annuleren",w -> showList());
                    });
                    while(System.currentTimeMillis()<until && !Thread.currentThread().isInterrupted()) {
                        Thread.sleep(interval);
                        JSONObject token;
                        try { token=MailProtocol.pollDevice(id,code); }
                        catch(MailProtocol.ApiError e) {
                            if("authorization_pending".equals(e.code)) continue;
                            if("slow_down".equals(e.code)) { interval+=5000L; continue; }
                            throw e;
                        }
                        String address=MailProtocol.microsoftAddress(token.getString("access_token"));
                        JSONObject a=MailAccounts.account(MailAccounts.MICROSOFT,address).put("client",id);
                        MailProtocol.applyMicrosoftToken(a,token);
                        MailProtocol.refresh(this,a); success(gen,a); return;
                    }
                    failure(gen,"De code is verlopen. Start de koppeling opnieuw.");
                } catch(InterruptedException stopped) { Thread.currentThread().interrupt(); }
                catch(Exception e) { failure(gen,"Microsoft heeft geen toegang verleend. Controleer de client-ID, Entra-appregistratie en de toestemming van je organisatie."); }
            });
        });
        Ui.button(this,page,"Annuleren",v -> showList());
    }
    @Override public void onBackPressed() { if(!listing) showList(); else super.onBackPressed(); }
    @Override protected void onDestroy() { handler.removeCallbacks(redraw); stop(); executor.shutdownNow(); super.onDestroy(); }
}
