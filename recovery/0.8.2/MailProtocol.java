package be.foscwidgets;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.Context;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import javax.net.ssl.*;

/** Only requests mailbox counters: no message bodies, subjects, or attachments. */
final class MailProtocol {
    static final String GOOGLE_SCOPE="https://www.googleapis.com/auth/gmail.metadata";
    static final String MS_SCOPE="https://graph.microsoft.com/Mail.ReadBasic https://graph.microsoft.com/User.Read offline_access";
    static final String MS_BASE="https://login.microsoftonline.com/common/oauth2/v2.0/";
    static final String GRAPH="https://graph.microsoft.com/v1.0/";
    static final int TIMEOUT=12000;

    // Native Google account authorization is attempted through the explicitly selected Android account.
    // If its authenticator does not expose this OAuth scope, use a Google app password instead.
    static final String GOOGLE_TOKEN_TYPE="oauth2:"+GOOGLE_SCOPE;
    static String googleToken(Context c,String name) throws Exception {
        android.os.Bundle result=AccountManager.get(c).getAuthToken(new Account(name,"com.google"),
            GOOGLE_TOKEN_TYPE,null,false,null,null).getResult(20,TimeUnit.SECONDS);
        String token=result.getString(AccountManager.KEY_AUTHTOKEN);
        if(token==null || token.isEmpty()) throw new ApiError("authorization_required");
        return token;
    }
    static int gmailCount(String address, String token) throws Exception {
        if(token==null || token.isEmpty()) throw new IOException("Google opnieuw koppelen");
        return count(json("https://gmail.googleapis.com/gmail/v1/users/" + encode(address) +
                "/labels/INBOX?fields=messagesUnread",token,null),"messagesUnread");
    }
    static String encode(String s) throws Exception { return URLEncoder.encode(s,"UTF-8"); }
    static String form(String... pairs) throws Exception {
        StringBuilder b=new StringBuilder();
        for(int i=0;i<pairs.length;i+=2) {
            if(i>0) b.append('&');
            b.append(encode(pairs[i])).append('=').append(encode(pairs[i+1]));
        }
        return b.toString();
    }
    static JSONObject json(String address, String token, String post) throws Exception {
        HttpsURLConnection c=(HttpsURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(TIMEOUT); c.setReadTimeout(TIMEOUT); c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept","application/json");
        if(token!=null) c.setRequestProperty("Authorization","Bearer "+token);
        try {
            if(post!=null) {
                c.setRequestMethod("POST"); c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
                byte[] data=post.getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(data.length);
                try(OutputStream out=c.getOutputStream()) { out.write(data); }
            }
            int status=c.getResponseCode();
            boolean ok=status>=200 && status<300;
            try(InputStream in=ok?c.getInputStream():c.getErrorStream()) {
                if(in==null) throw new IOException("HTTP "+status);
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] block=new byte[4096]; int n;
                while((n=in.read(block))!=-1) {
                    if(bytes.size()+n>262144) throw new IOException("Te groot antwoord");
                    bytes.write(block,0,n);
                }
                JSONObject obj=new JSONObject(bytes.toString("UTF-8"));
                if(!ok) {
                    Object err=obj.opt("error");
                    String code=err instanceof String?(String)err:"HTTP "+status;
                    // Never propagate provider response bodies, which may contain account data.
                    throw new ApiError(code.matches("[a-z_]{1,60}")?code:"HTTP "+status);
                }
                return obj;
            }
        } finally { c.disconnect(); }
    }
    static final class ApiError extends IOException {
        final String code;
        ApiError(String code) { super(code); this.code=code; }
    }
    static int count(JSONObject json,String field) throws Exception {
        int count=json.optInt(field,-1);
        if(count<0) throw new IOException("Geen geldig ongelezen aantal ontvangen");
        return count;
    }
    static JSONObject deviceCode(String client) throws Exception {
        return json(MS_BASE+"devicecode",null,form("client_id",client,"scope",MS_SCOPE));
    }
    static JSONObject pollDevice(String client,String code) throws Exception {
        return json(MS_BASE+"token",null,form("grant_type","urn:ietf:params:oauth:grant-type:device_code","client_id",client,"device_code",code));
    }
    static void applyMicrosoftToken(JSONObject account,JSONObject token) throws Exception {
        String access=token.getString("access_token");
        if(token.has("refresh_token")) account.put("refresh",token.getString("refresh_token"));
        if(account.optString("refresh").isEmpty()) throw new IOException("Geen vernieuwtoken ontvangen");
        account.put("access",access).put("expiry",System.currentTimeMillis()+1000L*Math.max(0,token.optLong("expires_in",300)-60));
    }
    static int microsoftCount(String token) throws Exception {
        return count(json(GRAPH+"me/mailFolders/inbox?%24select=unreadItemCount",token,null),"unreadItemCount");
    }
    static String microsoftAddress(String token) throws Exception {
        JSONObject me=json(GRAPH+"me?%24select=mail,userPrincipalName",token,null);
        String address=me.optString("mail","");
        if(address.isEmpty() || "null".equals(address)) address=me.optString("userPrincipalName","");
        if(address.isEmpty() || "null".equals(address)) throw new IOException("Geen accountadres ontvangen");
        return address;
    }
    static void refresh(Context c, JSONObject account) throws Exception {
        int unread;
        switch(account.getString("provider")) {
            case MailAccounts.TELENET:
                unread=imapCount("imap.telenet.be",account.getString("address"),account.getString("password"));
                break;
            case MailAccounts.GMAIL:
                String token=googleToken(c,account.getString("address"));
                try { unread=gmailCount(account.getString("address"),token); }
                catch(ApiError e) {
                    if(!"HTTP 401".equals(e.code)) throw e;
                    AccountManager.get(c).invalidateAuthToken("com.google",token);
                    unread=gmailCount(account.getString("address"),googleToken(c,account.getString("address")));
                }
                break;
            case MailAccounts.GMAIL_APP:
                unread=imapCount("imap.gmail.com",account.getString("address"),account.getString("password"));
                break;
            case MailAccounts.MICROSOFT:
                if(account.optLong("expiry")<System.currentTimeMillis()) {
                    applyMicrosoftToken(account,json(MS_BASE+"token",null,form(
                        "client_id",account.getString("client"),"grant_type","refresh_token",
                        "refresh_token",account.getString("refresh"),"scope",MS_SCOPE)));
                }
                try { unread=microsoftCount(account.getString("access")); }
                catch(ApiError e) {
                    if(!"HTTP 401".equals(e.code)) throw e;
                    applyMicrosoftToken(account,json(MS_BASE+"token",null,form(
                        "client_id",account.getString("client"),"grant_type","refresh_token",
                        "refresh_token",account.getString("refresh"),"scope",MS_SCOPE)));
                    unread=microsoftCount(account.getString("access"));
                }
                break;
            default: throw new IOException("Onbekende e-mailprovider");
        }
        account.put("count",unread).put("last",System.currentTimeMillis()).put("error","");
    }
    static String quoted(String input) throws IOException {
        if(input.indexOf('\r')>=0 || input.indexOf('\n')>=0 || input.indexOf(0)>=0) throw new IOException("Ongeldige invoer");
        return "\""+input.replace("\\","\\\\").replace("\"","\\\"")+"\"";
    }
    static int parseUnseen(String line) {
        Matcher m=Pattern.compile("(?i)\\bUNSEEN\\s+(\\d+)\\b").matcher(line);
        return m.find()?Integer.parseInt(m.group(1)):-1;
    }
    static int imapCount(String host,String address,String password) throws Exception {
        if(!"imap.telenet.be".equals(host) && !"imap.gmail.com".equals(host)) throw new IOException("Onbekende e-mailserver");
        try(Socket raw=new Socket()) {
            raw.connect(new InetSocketAddress(host,993),TIMEOUT);
            raw.setSoTimeout(TIMEOUT);
            SSLSocketFactory factory=(SSLSocketFactory)SSLSocketFactory.getDefault();
            try(SSLSocket socket=(SSLSocket)factory.createSocket(raw,host,993,true)) {
                SSLParameters params=socket.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS");
                socket.setSSLParameters(params); socket.setSoTimeout(TIMEOUT); socket.startHandshake();
                BufferedReader in=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));
                BufferedWriter out=new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8));
                String greeting=in.readLine();
                if(greeting==null || !greeting.toUpperCase(java.util.Locale.ROOT).startsWith("* OK")) throw new IOException("IMAP niet beschikbaar");
                command(in,out,"A1","LOGIN "+quoted(address)+" "+quoted(password),false);
                int number=command(in,out,"A2","STATUS INBOX (UNSEEN)",true);
                out.write("A3 LOGOUT\r\n"); out.flush();
                if(number<0) throw new IOException("Geen geldig IMAP-aantal ontvangen");
                return number;
            }
        }
    }
    private static int command(BufferedReader in,BufferedWriter out,String tag,String text,boolean status) throws Exception {
        out.write(tag+" "+text+"\r\n"); out.flush(); int unseen=-1;
        for(int i=0;i<1000;i++) {
            String line=in.readLine();
            if(line==null) break;
            if(status && line.toUpperCase(java.util.Locale.ROOT).startsWith("* STATUS ")) unseen=parseUnseen(line);
            if(line.startsWith(tag+" ")) {
                if(!line.toUpperCase(java.util.Locale.ROOT).startsWith(tag+" OK")) throw new IOException("IMAP-aanmelding of controle mislukt");
                return unseen;
            }
        }
        throw new IOException("IMAP-antwoord ontbreekt");
    }
}
