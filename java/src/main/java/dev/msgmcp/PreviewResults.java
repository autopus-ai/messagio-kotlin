package dev.msgmcp;

import java.util.List;
import java.util.Map;
import static dev.msgmcp.Models.*;

/** Projects the preview answer, including its optional advertising members. */
final class PreviewResults {
    static final List<String> CODES = AdvertisingResults.CODES;
    private static final List<String> OPTIONAL = List.of("compliance_warnings", "ad_keywords", "advertising", "price");

    private PreviewResults() {}

    static Preview preview(Map<String,Object> m) {
        Results.protocol(m.size() == 7 + AdvertisingResults.present(m, OPTIONAL));
        return new Preview(Results.type(m), Json.string(m,"title"), Json.string(m,"body"), Json.number(m,"title_bytes"),
            Json.number(m,"body_bytes"), Json.number(m,"media_count"), Json.string(m,"composition_digest"),
            AdvertisingResults.warnings(m), AdvertisingResults.keywords(m), AdvertisingResults.advertising(m),
            AdvertisingResults.price(m));
    }
}
