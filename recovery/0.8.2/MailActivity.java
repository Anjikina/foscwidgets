package be.foscwidgets;

import android.app.Activity;
import android.accounts.Account;
import android.accounts.AccountManager;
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
        page=MailUi.page(this,"E-mailbolletjes");
        MailUi.text(this,page,"Onafhankelijk van Samsung Email",20);
        MailUi.text(this,page,"Koppel je mailboxen eenmaal. Bij ongelezen berichten in minstens één geactiveerde Inbox verschijnt het rode bolletje op alle Samsung Email-tegels van foscwidgets. Je Samsung Email-meldingen mogen dan volledig uit. Andere apptegels gebruiken nog steeds Android-meldingen.",15);
        MailUi.text(this,page,MailAccounts.active(this)?"Rechtstreekse e-mailcontrole actief":"Nog geen actieve mailbox. De Samsung Email-tegels gebruiken Android-meldingen.",16);
        MailUi.text(this,page,"Controle-interval",20);
        int minutes=MailAccounts.intervalMinutes(this);
        MailUi.button(this,page,"Elke "+MailAccounts.intervalLabel(minutes)+" wijzigen",v -> chooseInterval());
        if(minutes<15) MailUi.text(this,page,BadgeSupport.allowed(this)
            ?"Snelle controle wanneer het scherm aanstaat. Met scherm uit is de geplande controle 15 minuten. Android kan controles uitstellen."
            :"Snelle controle vereist de meldingstoegang van foscwidgets (niet de meldingen van Samsung Email). Zonder die toegang plant Android elke 15 minuten een controle.",14);
        MailUi.button(this,page,"Nu controleren",v -> {
            MailAccounts.schedule(this,true);
            MailUi.toast(this,"Controle aangevraagd. De status wordt bijgewerkt zodra Android de controle uitvoert.");
        });
        MailUi.text(this,page,"Je mailboxen",20);
        try {
            JSONArray accounts=MailAccounts.read(this);
            if(accounts.length()==0) MailUi.text(this,page,"Voeg de e-mailaccounts toe die je in Samsung Email gebruikt.",15);
            for(int i=0;i<accounts.length();i++) {
                JSONObject a=accounts.getJSONObject(i);
                String id=a.getString("id"), provider=a.getString("provider"), address=a.getString("address");
                boolean enabled=a.optBoolean("enabled",true);
                int count=a.optInt("count",-1);
                long last=a.optLong("last",0);
                String status=!enabled?"Uitgeschakeld":count<0?"Nog niet gecontroleerd":count+" ongelezen";
                if(last>0) status+=" · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(last));
                if(enabled && !a.optString("error").isEmpty()) status+="\n"+a.optString("error")+" Laatste bekende aantal blijft behouden.";
                MailUi.text(this,page,provider+" · "+address+"\n"+status,16);
                MailUi.button(this,page,enabled?"Niet meer meetellen":"Opnieuw meetellen",v -> change(id,!enabled));
                MailUi.button(this,page,"Account verwijderen",v -> new AlertDialog.Builder(this).setTitle("Account verwijderen?")
                    .setMessage("Alle lokaal opgeslagen gegevens van dit account worden verwijderd. Samsung Email blijft ongewijzigd.")
                    .setNegativeButton("Annuleren",null).setPositiveButton("Verwijderen",(d,w) -> change(id,null)).show());
            }
        } catch(Exception e) { MailUi.text(this,page,"De beveiligde accountopslag is niet beschikbaar. De opgeslagen accounts zijn niet gewist.",16); }
        MailUi.text(this,page,"Account toevoegen",20);
        MailUi.button(this,page,"Telenet",v -> telenet());
        MailUi.button(this,page,"Gmail via Google-aanmelding (proef)",v -> gmail());
        MailUi.button(this,page,"Gmail via app-wachtwoord",v -> gmailAppPassword());
        MailUi.button(this,page,"Microsoft 365 / Outlook",v -> microsoft());
        MailUi.text(this,page,"Android kan geplande controles uitstellen om de batterij te sparen. Bij openen van foscwidgets of aanzetten van het scherm wordt een extra controle aangevraagd. Tik op Nu controleren voor een extra controle. De mailboxcontrole downloadt geen berichten en plaatst zelf geen statusbalkmeldingen. Afzonderlijke apptegels gebruiken zoals voorheen hun eigen Samsung-pictogrambadge.",14);
        MailUi.button(this,page,"Terug",v -> finish());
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
        } catch(Exception e) { MailUi.toast(this,"Wijziging kon niet worden opgeslagen."); }
    }
    private void setup(String title) { stop(); listing=false; page=MailUi.page(this,title); }
    private EditText email(LinearLayout p) {
        EditText e=MailUi.input(this,p,"E-mailadres","");
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        e.setAutofillHints(android.view.View.AUTOFILL_HINT_EMAIL_ADDRESS);
        return e;
    }
    private boolean validEmail(String address) {
        if(!Patterns.EMAIL_ADDRESS.matcher(address).matches()) { MailUi.toast(this,"Vul een geldig e-mailadres in."); return false; }
        return true;
    }
    private void busy(String title) {
        listing=false; page=MailUi.page(this,title);
        MailUi.text(this,page,"Verbinding testen…",18);
        MailUi.button(this,page,"Annuleren",v -> showList());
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
                MailUi.toast(this,"Mailbox gekoppeld.");
            } catch(Exception e) { failure(gen,"Account kon niet veilig worden opgeslagen."); }
        });
    }
    private void telenet() {
        setup("Telenet koppelen");
        MailUi.text(this,page,"De app vraagt alleen het aantal ongelezen berichten in INBOX op bij imap.telenet.be via TLS (poort 993). Het wachtwoord wordt versleuteld bewaard op dit toestel, niet verzonden naar foscwidgets of GitHub.",15);
        EditText address=email(page), password=MailUi.input(this,page,"E-mailwachtwoord","");
        password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setAutofillHints(android.view.View.AUTOFILL_HINT_PASSWORD);
        MailUi.button(this,page,"Test en koppel",v -> {
            String name=address.getText().toString().trim(), secret=password.getText().toString();
            if(!validEmail(name) || secret.isEmpty()) { if(secret.isEmpty()) MailUi.toast(this,"Vul het wachtwoord in."); return; }
            password.setText(""); busy("Telenet koppelen"); final int gen=generation;
            task=executor.submit(() -> {
                try {
                    JSONObject a=MailAccounts.account(MailAccounts.TELENET,name).put("password",secret);
                    MailProtocol.refresh(this,a); success(gen,a);
                } catch(Exception e) { failure(gen,"Controleer het e-mailadres, e-mailwachtwoord en de internetverbinding."); }
            });
        });
        MailUi.button(this,page,"Annuleren",v -> showList());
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
        MailUi.text(this,page,"Google-aanmelding via het Android-account (proef). foscwidgets vraagt alleen het ongelezen aantal van Inbox op. Sommige Google-accounts ondersteunen deze koppeling niet; kies dan Gmail via app-wachtwoord.",15);
        MailUi.text(this,page,"Voor Gmail API: activeer de API in Google Cloud, registreer een Android OAuth-client voor "+getPackageName()+" met de SHA-1 van deze app en voeg je account toe als testgebruiker indien nodig.",15);
        final String sha=signingSha1();
        MailUi.text(this,page,"SHA-1: "+sha,14);
        MailUi.button(this,page,"SHA-1 kopiëren",v -> {
            android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);
            if(cm!=null) cm.setPrimaryClip(ClipData.newPlainText("SHA-1",sha));
        });
        MailUi.button(this,page,"Kies een Google-account",v -> {
            try { startActivityForResult(AccountManager.newChooseAccountIntent(null,null,new String[]{"com.google"},null,null,null,null),GOOGLE_AUTH); }
            catch(Exception e) { MailUi.toast(this,"Google-accountkiezer niet beschikbaar. Gebruik het Gmail-app-wachtwoord."); }
        });
        MailUi.button(this,page,"Annuleren",v -> showList());
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=GOOGLE_AUTH) return;
        if(result!=RESULT_OK || data==null) { showList(); return; }
        String name=data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
        String type=data.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE);
        if(name==null || !"com.google".equals(type)) { showList(); return; }
        googleEmail=name; int gen=generation; busy("Gmail koppelen");
        try {
            AccountManager.get(this).getAuthToken(new Account(name,type),MailProtocol.GOOGLE_TOKEN_TYPE,
                Bundle.EMPTY,this,future -> {
                    if(gen!=generation || isFinishing() || isDestroyed()) return;
                    try {
                        String token=future.getResult().getString(AccountManager.KEY_AUTHTOKEN);
                        if(token==null || token.isEmpty()) throw new IllegalStateException();
                        task=executor.submit(() -> {
                            try {
                                JSONObject a=MailAccounts.account(MailAccounts.GMAIL,name)
                                    .put("count",MailProtocol.gmailCount(name,token)).put("last",System.currentTimeMillis());
                                success(gen,a);
                            } catch(Exception e) { failure(gen,"Gmail API-koppeling mislukt. Controleer de Google-registratie of gebruik het Gmail-app-wachtwoord."); }
                        });
                    } catch(Exception e) { failure(gen,"Google heeft geen toegang verleend via het Android-account. Gebruik desgewenst een Gmail-app-wachtwoord."); }
                },handler);
        } catch(Exception e) { failure(gen,"Google-aanmelding is niet beschikbaar. Gebruik desgewenst een Gmail-app-wachtwoord."); }
    }
    private void gmailAppPassword() {
        setup("Gmail via app-wachtwoord");
        MailUi.text(this,page,"Gebruik uitsluitend een apart Google-app-wachtwoord van 16 tekens, niet je gewone Google-wachtwoord. Schakel tweestapsverificatie in en maak het app-wachtwoord in je Google-account. Dit is een optionele koppeling; het wordt lokaal versleuteld bewaard en alleen aan de Google IMAP-server gestuurd.",15);
        MailUi.button(this,page,"App-wachtwoord maken bij Google",v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://myaccount.google.com/apppasswords"))); }
            catch(ActivityNotFoundException e) { MailUi.toast(this,"Open myaccount.google.com/apppasswords in je browser."); }
        });
        EditText address=email(page),password=MailUi.input(this,page,"App-wachtwoord","");
        password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        MailUi.button(this,page,"Test en koppel",v -> {
            String name=address.getText().toString().trim(), secret=password.getText().toString().replace(" ","");
            if(!validEmail(name)) return;
            if(!secret.matches("[a-zA-Z0-9]{16}")) { MailUi.toast(this,"Vul het afzonderlijke app-wachtwoord van 16 tekens in."); return; }
            password.setText(""); busy("Gmail koppelen"); final int gen=generation;
            task=executor.submit(() -> {
                try {
                    JSONObject a=MailAccounts.account(MailAccounts.GMAIL_APP,name).put("password",secret);
                    MailProtocol.refresh(this,a); success(gen,a);
                } catch(Exception e) { failure(gen,"Controleer het Gmail-app-wachtwoord, of je Google-account app-wachtwoorden toestaat en de internetverbinding."); }
            });
        });
        MailUi.button(this,page,"Annuleren",v -> showList());
    }
    private void microsoft() {
        setup("Microsoft 365 koppelen");
        MailUi.text(this,page,"Microsoft vereist een eigen Entra-appregistratie: openbare client (Allow public client flows = Yes), gedelegeerde Microsoft Graph-rechten Mail.ReadBasic en User.Read. Het accounttype moet overeenkomen met jouw Microsoft-account. Gebruik de Application (client) ID, geen geheim of wachtwoord.",15);
        EditText client=MailUi.input(this,page,"Application (client) ID","");
        MailUi.button(this,page,"Koppelen via Microsoft",v -> {
            String id=client.getText().toString().trim();
            try { UUID parsed=UUID.fromString(id); if(!parsed.toString().equalsIgnoreCase(id)) throw new IllegalArgumentException(); }
            catch(Exception e) { MailUi.toast(this,"Vul de geldige Application (client) ID in."); return; }
            busy("Microsoft 365 koppelen"); int gen=generation;
            task=executor.submit(() -> {
                try {
                    JSONObject device=MailProtocol.deviceCode(id);
                    final String userCode=device.getString("user_code"), code=device.getString("device_code");
                    long until=System.currentTimeMillis()+1000L*device.getLong("expires_in");
                    long interval=1000L*Math.max(5,device.optInt("interval",5));
                    runOnUiThread(() -> {
                        if(gen!=generation || isFinishing() || isDestroyed()) return;
                        page=MailUi.page(this,"Microsoft aanmelden");
                        MailUi.text(this,page,"Open de officiële Microsoft-aanmeldpagina en vul deze zelf aangevraagde code in. Kies de mailbox die je wilt koppelen en bevestig de toestemmingen.",16);
                        MailUi.text(this,page,userCode,28);
                        MailUi.button(this,page,"Open microsoft.com/devicelogin",w -> {
                            try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://microsoft.com/devicelogin"))); }
                            catch(ActivityNotFoundException e) { MailUi.toast(this,"Open microsoft.com/devicelogin in je browser."); }
                        });
                        MailUi.text(this,page,"Wacht op toestemming…",16);
                        MailUi.button(this,page,"Annuleren",w -> showList());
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
        MailUi.button(this,page,"Annuleren",v -> showList());
    }
    @Override public void onBackPressed() { if(!listing) showList(); else super.onBackPressed(); }
    @Override protected void onDestroy() { handler.removeCallbacks(redraw); stop(); executor.shutdownNow(); super.onDestroy(); }
}
