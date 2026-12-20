package be.foscwidgets;

import org.junit.Test;
import static org.junit.Assert.*;
import org.json.JSONObject;

public class MailProtocolTests {
    @Test public void imapCountParsing() {
        assertEquals(7,MailProtocol.parseUnseen("* STATUS INBOX (UNSEEN 7)"));
        assertEquals(0,MailProtocol.parseUnseen("* STATUS \"INBOX\" (unseen 0)"));
        assertEquals(-1,MailProtocol.parseUnseen("* STATUS INBOX (MESSAGES 15)"));
    }
    @Test public void imapLoginEscaping() throws Exception {
        assertEquals("\"a\\\"b\\\\c\"",MailProtocol.quoted("a\"b\\c"));
        try { MailProtocol.quoted("a\r\nB"); fail("Injection not rejected"); }
        catch(java.io.IOException expected) { }
    }
    @Test public void countZeroIsNotAnError() throws Exception {
        assertEquals(0,MailProtocol.count(new JSONObject("{\"messagesUnread\":0}"),"messagesUnread"));
        try { MailProtocol.count(new JSONObject(),"messagesUnread"); fail("Missing field treated as zero"); }
        catch(java.io.IOException expected) { }
    }
}