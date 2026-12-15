package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Public types for head 82: the recipient file intake (RFL01), the stored evidence and its
 * parse (RFL02), the stored bytes (RFL03), a composed input (RFL04) and the restoration of one
 * (RFL05, RFL06).
 *
 * NOTHING HERE SENDS. {@link RestoredInput} is an input: it carries the parsed recipients, the
 * resources the original send named and which of them are gone, and it has no schedule, no
 * charge and no provider binding. It is deliberately a record with no capability on it -
 * sending is a separate, explicit act on the channel's own acceptance row, which is a
 * different family of this client - so a caller that holds a restoration holds data, not a
 * send it can trigger by accident.
 *
 * {@link RestoredInput#sendable()} is a fact about those resources, not a permission: it is
 * false whenever any named resource is gone, and the missing ones are listed rather than
 * dropped or substituted.
 */
public final class MemberRecipientFileModels {
    private MemberRecipientFileModels() {}

    /** The two channels whose recipient files this intake accepts. */
    public enum RecipientFileChannel { KAKAO, RCS }
    /** The two content types the intake accepts. A spreadsheet is not one of them. */
    public enum RecipientFileContentType {
        CSV("text/csv"), PLAIN("text/plain");
        private final String wire;
        RecipientFileContentType(String wire) { this.wire = wire; }
        public String wire() { return wire; }
        public static RecipientFileContentType of(String value) {
            for (RecipientFileContentType type : values())
                if (type.wire.equals(value)) return type;
            throw MsgmcpException.protocol();
        }
    }
    /** The five kinds of resource a restoration can report as gone. */
    public enum UnavailableKind {
        KAKAO_TEMPLATE("kakao_template"), KAKAO_FALLBACK("kakao_fallback"),
        RCS_BRAND("rcs_brand"), RCS_CHATBOT("rcs_chatbot"), RCS_FALLBACK("rcs_fallback");
        private final String wire;
        UnavailableKind(String wire) { this.wire = wire; }
        public String wire() { return wire; }
        public static UnavailableKind of(String value) {
            for (UnavailableKind kind : values())
                if (kind.wire.equals(value)) return kind;
            throw MsgmcpException.protocol();
        }
    }

    /** The upload. The bytes are stored exactly as given and are never rewritten. */
    public record RecipientFileUpload(RecipientFileChannel channel, String originalName,
        RecipientFileContentType contentType, String contentBase64) {}

    /**
     * One stored file and the parse derived from it. The upload is content-addressed, so
     * identical bytes answer the same file with its original uploader and instant, and still a
     * new parse: a second reading of the same bytes must not rewrite the first.
     */
    public record RecipientFile(String fileId, String parseId, RecipientFileChannel channel,
        long byteSize, String contentDigest, String originalName,
        RecipientFileContentType contentType, String uploadedBy, Instant uploadedAt,
        Instant expiresAt, long rowCount, List<String> variableColumns) {
        public RecipientFile { variableColumns = List.copyOf(variableColumns); }
    }

    /** The stored bytes, read under the same workspace key as the metadata. */
    public record RecipientFileBytes(String fileId, String originalName,
        RecipientFileContentType contentType, String contentDigest, String contentBase64) {}

    /**
     * The resources an input names. Kakao names its original send group; RCS names its brand
     * read binding and brand. Every other identifier is recorded as stated, not resolved.
     */
    public record RecipientInputRequest(String parseId, RecipientFileChannel channel,
        Map<String,String> resources) {
        public RecipientInputRequest { resources = Map.copyOf(resources); }
        public RecipientInputRequest(String parseId, RecipientFileChannel channel) {
            this(parseId, channel, Map.of());
        }
    }

    /** One composed input: a record of what a send would name, not a send. */
    public record RecipientInput(String inputId, String parseId, String fileId,
        RecipientFileChannel channel, String createdBy, Instant createdAt, long rowCount,
        RecipientInputRequest resources) {}

    /** One parsed row: its position in the file, its recipient and its variables. */
    public record RecipientRow(long ordinal, String recipient, Map<String,String> variables) {
        public RecipientRow { variables = Map.copyOf(variables); }
    }

    /** A resource the original send named that the restoration can no longer offer. */
    public record UnavailableResource(UnavailableKind kind, String id, String reason) {}

    /** A restored input. It carries recipients and what is gone, and no send of any kind. */
    public record RestoredInput(String restoreId, String restoredBy, Instant restoredAt,
        long rowCount, RecipientInput input, List<RecipientRow> recipients,
        List<UnavailableResource> unavailable, boolean sendable) {
        public RestoredInput {
            recipients = List.copyOf(recipients);
            unavailable = List.copyOf(unavailable);
        }
        /** The first missing resource, when there is one. A caller reports it, never routes around it. */
        public Optional<UnavailableResource> firstUnavailable() {
            return unavailable.isEmpty() ? Optional.empty() : Optional.of(unavailable.get(0));
        }
    }
}
