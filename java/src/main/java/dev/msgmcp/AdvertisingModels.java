package dev.msgmcp;

import java.time.Instant;
import static dev.msgmcp.Models.MessageType;

/** Head-122 advertising request options and the advertising values a send or preview answers. */
public final class AdvertisingModels {
    private AdvertisingModels() {}
    /**
     * The advertising request fields, each valid only with ADVERTISEMENT; null keeps the server
     * default. compose is auto (default: the server inserts the label, sender name and footer) or
     * manual; senderName is 1-20 characters within 60 UTF-8 bytes and overrides the workspace
     * display name; nightPolicy is defer (default), refuse or allow inside 20:50-08:01 KST.
     */
    public record AdOptions(String compose, String senderName, String nightPolicy) {
        static final AdOptions NONE = new AdOptions(null, null, null);
    }
    /** An advertising send asked inside the night window and reserved for the next 08:01 KST. */
    public record Deferral(String status, Instant scheduledAt, Instant deferredFrom) {}
    /**
     * What the server did to an ADVERTISEMENT message. renderedPrefix and renderedSuffix are the
     * exact text put before and after the member's body; titleLabelFix is empty without a title;
     * addedBytes may be negative. Absent optional members are null.
     */
    public record AdvertisingComposition(boolean applied, String compose, String senderName, String optOutNumber,
        String titleLabelFix, String labelFix, boolean senderInserted, boolean footerAppended, String renderedPrefix,
        String renderedSuffix, long addedBytes, MessageType typeBefore, MessageType typeAfter) {}
    /**
     * KRW minor units (scale 2). unitMinor and costMinor are null while the product has no
     * published rate; before is present only when the advertising text changed the type.
     */
    public record MessagePrice(MessageType resolvedType, Long unitMinor, Long costMinor, PriceBefore before) {}
    public record PriceBefore(MessageType resolvedType, Long unitMinor) {}
}
