package dev.msgmcp;

import java.util.List;
import java.util.Map;

// Generated from contracts/v1/message-list.schema.json by
// scripts/client-ci-channels.mjs. Do not edit by hand.
/** Declared reporting channel set, in contract order. */
public final class MessageChannels {
    private MessageChannels() {}
    static final List<String> ALL = List.of("SMS", "LMS", "MMS", "ALIMTALK", "FRIENDTALK", "RCS", "NAVERTALK");
    /** Largest stored body each channel admits, as the contract declares it. */
    static final Map<String,Integer> BODY_BYTE_CEILINGS = Map.of(
        "SMS", 2000,
        "LMS", 2000,
        "MMS", 2000,
        "ALIMTALK", 4000,
        "FRIENDTALK", 4000,
        "RCS", 2000,
        "NAVERTALK", 4000);
}
