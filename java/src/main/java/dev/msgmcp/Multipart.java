package dev.msgmcp;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A multipart/form-data body: the parts in order, each with its own content type. */
public final class Multipart {
    private Multipart() {}

    /** One form field. The data is copied, so a later change by the caller is not sent. */
    public record Part(String name, String contentType, byte[] data) {
        public Part {
            MsgmcpException.require(name != null && name.matches("[A-Za-z0-9_.-]{1,64}")
                && contentType != null && contentType.matches("[!-~](?:[ -~]{0,126}[!-~])?") && data != null);
            data = data.clone();
        }
        @Override public byte[] data() { return data.clone(); }
    }

    /** Reads {@code {"multipart":[{"name","content_type","data_base64"}]}}, the conformance form. */
    public static List<Part> fromJson(Object value) {
        return Wire.list(Wire.required(Wire.object(value), "multipart", v -> v), row -> {
            Map<?, ?> part = Wire.object(row);
            return new Part(Wire.required(part, "name", Wire::string), Wire.required(part, "content_type", Wire::string),
                Base64.getDecoder().decode(Wire.required(part, "data_base64", Wire::string)));
        });
    }

    record Encoded(String contentType, byte[] body) {}

    /** The one part of a binary upload (an image) as the raw body with its own content type. */
    static Encoded binary(List<Part> parts) {
        MsgmcpException.require(parts != null && parts.size() == 1);
        return new Encoded(parts.get(0).contentType, parts.get(0).data());
    }

    static Encoded encode(List<Part> parts) {
        MsgmcpException.require(parts != null && !parts.isEmpty());
        String boundary = "msgmcp-" + UUID.randomUUID();
        for (Part part : parts)
            while (new String(part.data, StandardCharsets.ISO_8859_1).contains(boundary)) boundary = "msgmcp-" + UUID.randomUUID();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Part part : parts) {
            out.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + part.name
                + "\"\r\nContent-Type: " + part.contentType + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.writeBytes(part.data);
            out.writeBytes("\r\n".getBytes(StandardCharsets.US_ASCII));
        }
        out.writeBytes(("--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return new Encoded("multipart/form-data; boundary=" + boundary, out.toByteArray());
    }
}
