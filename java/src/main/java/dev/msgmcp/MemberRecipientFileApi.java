package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberRecipientFileModels.*;

/**
 * Head 82's member surface: the recipient file intake (RFL01), the file with its parse (RFL02),
 * the stored bytes (RFL03), a composed input (RFL04), the restoration of one (RFL05) and the
 * restoration read (RFL06).
 *
 * NOTHING HERE SENDS. The intake stores evidence and derives a parse; the restore rebuilds an
 * input and reports what the original send no longer has. Nothing is charged and no provider is
 * reached, and {@link RestoredInput} carries no send of any kind: composing an actual send is a
 * separate, explicit act on the channel's own acceptance row, in another family of this client.
 *
 * The intake is JSON with the file inline, so this client performs the whole row - there is no
 * separate byte channel to fake. It is idempotent on content: identical bytes answer the same
 * file with its original uploader and instant, and still a new parse.
 *
 * A file the intake refuses is refused whole: nothing is persisted, so there is no partial list
 * to go on to send. That refusal names the line and column that failed.
 */
public final class MemberRecipientFileApi {
    /** The declared request bound of the intake: the file inline, base64, plus its envelope. */
    private static final int UPLOAD_BYTES = 1441792;
    /** The declared request bound of a composed input. */
    private static final int INPUT_BYTES = 2048;
    private final MemberRoutes routes;
    MemberRecipientFileApi(MemberRoutes routes) { this.routes = routes; }

    /**
     * RFL01. The base64 is the caller's: it is neither re-encoded nor repaired here, because a
     * payload this client rewrote would no longer be the file the member uploaded.
     */
    public RecipientFile upload(RecipientFileUpload upload) {
        MsgmcpException.require(upload != null);
        MsgmcpException.require(upload.channel() != null && upload.contentType() != null);
        String name = upload.originalName();
        MsgmcpException.require(name != null && !name.isEmpty() && name.length() <= 255);
        String payload = upload.contentBase64();
        MsgmcpException.require(payload != null && payload.length() >= 4
            && payload.length() <= 1398104 && payload.length() % 4 == 0
            && payload.matches("[A-Za-z0-9+/]+={0,2}"));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("channel", upload.channel().name());
        body.put("original_name", name);
        body.put("content_type", upload.contentType().wire());
        body.put("content_base64", payload);
        return MemberRecipientFileResults.file(routes.accept(routes.v1("/recipient-files"),
            "POST", Json.write(body), null, UPLOAD_BYTES, 201).body());
    }

    /** RFL02. The file, its parse and the variable columns the parse found. */
    public RecipientFile file(String fileId) {
        return MemberRecipientFileResults.file(
            routes.read(routes.v1("/recipient-files/" + Inputs.segment(fileId))));
    }

    /**
     * RFL03. The stored bytes, inline, under the same workspace key as the metadata. The
     * digest is answered beside them so a caller can check what it got; nothing is hashed here.
     */
    public RecipientFileBytes download(String fileId) {
        String url = routes.v1("/recipient-files/" + Inputs.segment(fileId) + "/download");
        return MemberRecipientFileResults.bytes(routes.read(url), fileId);
    }

    /**
     * RFL04. Records what a send would name against one parse. Every identifier beyond the
     * parse and the channel is recorded as stated and is not resolved here.
     */
    public RecipientInput composeInput(RecipientInputRequest request) {
        MsgmcpException.require(request != null);
        String parse = request.parseId();
        MsgmcpException.require(parse != null && !parse.isEmpty() && parse.length() <= 64);
        MsgmcpException.require(request.channel() != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("parse_id", parse);
        body.put("channel", request.channel().name());
        request.resources().forEach((key, value) -> {
            MsgmcpException.require(MemberRecipientFileResults.RESOURCE_KEYS.contains(key));
            MsgmcpException.require(value != null && !value.isEmpty() && value.length() <= 128);
            body.put(key, value);
        });
        return MemberRecipientFileResults.input(routes.accept(
            routes.v1("/recipient-file-inputs"), "POST", Json.write(body), null,
            INPUT_BYTES, 201).body());
    }

    /**
     * RFL05. Rebuilds the input from the group the original send named. It spends nothing and
     * reaches no provider, and what it answers is an input: when it is not sendable, the
     * resources that are gone are named rather than dropped or substituted.
     */
    public RestoredInput restoreInput(String inputId) {
        String url = routes.v1("/recipient-file-inputs/" + Inputs.segment(inputId) + "/restore");
        return MemberRecipientFileResults.restored(
            routes.accept(url, "POST", null, null, INPUT_BYTES, 201).body());
    }

    /** RFL06. Reads a restoration back, unchanged: restoring again would mint a new one. */
    public RestoredInput restore(String restoreId) {
        String url = routes.v1("/recipient-file-restores/" + Inputs.segment(restoreId));
        return MemberRecipientFileResults.restored(routes.read(url));
    }
}
