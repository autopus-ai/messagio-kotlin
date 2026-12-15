package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import dev.msgmcp.sdk.generated.MsgmcpApi;
import dev.msgmcp.sdk.generated.model.BillingPublicQuoteRequest;
import dev.msgmcp.sdk.generated.model.MessageComposition;
import dev.msgmcp.sdk.generated.model.PublicP3SenderCreateRequest;
import dev.msgmcp.sdk.generated.model.PublicP3SuppressionCreateRequest;
import dev.msgmcp.sdk.generated.model.PublicP3SuppressionReleaseRequest;
import static dev.msgmcp.CustomerCalls.body;
import static dev.msgmcp.CustomerCalls.map;
import static dev.msgmcp.CustomerCalls.number;
import static dev.msgmcp.Models.*;

/**
 * Synchronous API-key client. Retries only the calls the contract marks safe ({@link RetryOptions});
 * retain the same idempotency key for reconciliation. The two paths outside the generated
 * operations ({@code get} here and the legacy transport) send one attempt.
 * Every route the contract declares is delegated to the generated operations ({@link #api()}),
 * so origins, escaping, caps and error parsing are the conformance-tested runtime core's; this
 * class keeps its typed inputs and the stricter result checks on top.
 */
public final class MsgmcpClient {
    private final String p5Origin;
    private final Transport transport;
    private final MsgmcpApi api;
    public MsgmcpClient(String publicBaseURL, String p5BaseURL, String apiKey) {
        this(publicBaseURL, p5BaseURL, apiKey, RetryOptions.DEFAULT);
    }
    /** The same client with explicit retry settings; {@link RetryOptions#NONE} is one attempt per call. */
    public MsgmcpClient(String publicBaseURL, String p5BaseURL, String apiKey, RetryOptions retry) {
        String publicOrigin = Transport.origin(publicBaseURL); p5Origin = Transport.origin(p5BaseURL);
        transport = new Transport(apiKey);
        MsgmcpException.require(retry != null);
        ApiRuntime.Builder runtime = ApiRuntime.builder().publicOrigin(publicOrigin).p5Origin(p5Origin).apiKey(apiKey);
        if (retry.maxRetries() != null) runtime.maxRetries(retry.maxRetries());
        if (retry.totalTimeout() != null) runtime.totalTimeout(retry.totalTimeout());
        api = new MsgmcpApi(runtime.build());
    }
    /** The generated operations this client delegates to, bound to the same origins and key. */
    public MsgmcpApi api() { return api; }
    private Map<String,Object> get(String origin, String path) {
        return transport.json(origin + path,"GET",null,null,null,200);
    }
    public Message send(Composition input, String idempotencyKey) {
        Inputs.visible(idempotencyKey,128);
        return Results.message(map(api.messages().send(body(Inputs.composition(input),MessageComposition::fromJson),idempotencyKey)));
    }
    /**
     * The group form of the same route: one request addresses up to a hundred recipients that
     * each carry their own variables, under one idempotency key. The answer is one masked
     * status per recipient in request order and carries no single message identifier.
     */
    public MessageGroup send(GroupComposition input, String idempotencyKey) {
        Inputs.visible(idempotencyKey,128);
        return Results.group(map(api.messages().send(body(Inputs.group(input),MessageComposition::fromJson),idempotencyKey)));
    }
    public Preview preview(Composition input) {
        return Results.preview(map(api.messages().preview(body(Inputs.composition(input),MessageComposition::fromJson))));
    }
    public Message getMessage(String id) { return MessageDetailResults.storedMessage(map(api.messages().getMessage(id))); }
    /**
     * The same status route as {@link #getMessage}, projected as the channel-aware detail a
     * deployment with that boundary serves: the stored channel, the delivery classification,
     * the group linkage when the row has one and, for a Kakao Alimtalk row, the contract
     * version. It still reports no content, and the body's byte count is checked against its
     * own channel's contract ceiling rather than a number written here.
     */
    public MessageDetail getMessageDetail(String id) {
        return MessageDetailResults.detail(map(api.messages().getMessage(id)));
    }
    public Page listMessages(PageQuery query) {
        Map<String,String> v = Inputs.page(query,"after_id");
        return Results.page(map(api.messages().listMessages(v.get("after_id"),number(v.get("limit")))),"messages","next_after_id");
    }
    public Page searchMessages(MessageFilter filter, PageQuery query) {
        return searchMessages(filter, query, MessageSort.IDENTIFIER);
    }
    // The newest-first order pages on the compound creation-instant/identifier keyset, so its
    // cursor is checked against the page's last row exactly as the identifier order is.
    public Page searchMessages(MessageFilter filter, PageQuery query, MessageSort sort) {
        return searchMessages(filter, query, sort, null);
    }
    /**
     * The search read with the opt-in content axis. {@code bodyContains} is a bounded
     * case-insensitive substring of the message body, two to a hundred characters, and it
     * exists on this read alone: the summary, the aggregate and the export do not consult the
     * body copy and refuse the axis, so there is no way to pass it to them from this client.
     *
     * <p>The copy is an opt-in: a workspace that has not opted in is refused with
     * {@link Models.BodySearchNotEnabled} rather than served an empty page. It is not
     * retroactive - a message accepted before the opt-in has no copy and is never matched -
     * and it is retained ninety days and then swept. No body is ever projected back: the axis
     * only narrows which rows the page holds.
     */
    public Page searchMessages(MessageFilter filter, PageQuery query, MessageSort sort,
            String bodyContains) {
        MsgmcpException.require(sort != null);
        Map<String,String> values = Inputs.filter(filter); values.putAll(Inputs.page(query,"after_id"));
        if (sort == MessageSort.RECENT) values.put("sort", "recent");
        if (bodyContains != null) {
            // Passed verbatim: the server decides the match, so nothing is trimmed or folded.
            MsgmcpException.require(bodyContains.length() >= 2 && bodyContains.length() <= 100);
            values.put("body_contains", bodyContains);
        }
        Page page;
        try {
            Map<String,Object> answer = map(api.messages().searchMessages(values.get("after_id"),bodyContains,
                values.get("from"),null,number(values.get("limit")),null,null,values.get("sort"),values.get("status"),
                null,null,values.get("to"),values.get("type")));
            page = Results.page(answer,"messages","next_after_id",sort == MessageSort.RECENT);
        } catch (MsgmcpException failure) {
            if ("body_search_not_enabled".equals(failure.code()))
                throw new BodySearchNotEnabled(failure.status());
            throw failure;
        }
        for (Map<String,Object> item : page.items()) Results.protocol(!Results.type(item).equals(MessageType.MMS) && Json.number(item,"media_count") == 0);
        return page;
    }
    // One bounded aggregate over exactly the rows the search filter selects.
    public Map<String,Object> aggregateMessages(AggregateDimension dimension, MessageFilter filter) {
        Map<String,String> values = Inputs.aggregate(dimension, filter);
        return MessageAggregateResults.aggregate(
            map(api.messages().aggregateMessages(values.get("dimension"),values.get("from"),null,null,null,
                values.get("status"),null,null,values.get("to"),values.get("type"))),
            values.get("dimension"), filter.from(), filter.to());
    }
    public Map<String,Object> summarizeMessages(MessageFilter filter) {
        Map<String,String> v = Inputs.filter(filter);
        Map<String,Object> result = map(api.messages().summarizeMessages(v.get("from"),null,null,null,v.get("status"),
            null,null,v.get("to"),v.get("type")));
        Results.protocol(Json.string(result,"from").equals(Inputs.time(filter.from()))
            && Json.string(result,"to").equals(Inputs.time(filter.to())));
        return Results.summary(result);
    }
    public Map<String,Object> messageMetrics(MetricsWindow window) {
        Map<String,String> values = Inputs.metrics(window);
        int months = Integer.parseInt(values.get("months"));
        return Results.metrics(map(api.messages().messageMetrics((long) months,values.get("type"),values.get("until"))),months);
    }
    public Sender createSender(SenderCreateInput input) {
        return Results.createdSender(map(api.senders().createSender(body(Inputs.sender(input),PublicP3SenderCreateRequest::fromJson))),input);
    }
    public Sender getSender(String senderId) {
        return Results.sender(map(api.senders().getSender(senderId)),senderId);
    }
    public SenderHistoryPage listSenderHistory(String senderId, SenderQuery query) {
        Map<String,String> v = Inputs.senderPage(query);
        return Results.senderHistory(map(api.senders().listSenderHistory(senderId,v.get("cursor"),number(v.get("limit")))),query);
    }
    public Page listSenders(PageQuery query) {
        Map<String,String> v = Inputs.page(query,"cursor");
        return Results.page(map(api.senders().listSenders(v.get("cursor"),number(v.get("limit")))),"senders","next_cursor");
    }
    public Suppression createSuppression(SuppressionCreateInput input) {
        return Results.createdSuppression(map(api.suppressions().createSuppression(
            body(Inputs.suppression(input),PublicP3SuppressionCreateRequest::fromJson))),input);
    }
    public Suppression releaseSuppression(String suppressionId, SuppressionReleaseInput input) {
        return Results.releasedSuppression(map(api.suppressions().releaseSuppression(suppressionId,
            body(Inputs.suppressionRelease(input),PublicP3SuppressionReleaseRequest::fromJson))),suppressionId,input);
    }
    public Page listSuppressions(SuppressionQuery query) {
        Map<String,String> values = Inputs.page(query == null ? null : new PageQuery(query.limit(),query.cursor()),"cursor");
        if (query != null && query.senderId() != null) { Inputs.visible(query.senderId(),128); values.put("sender_id",query.senderId()); }
        Page result = Results.page(map(api.suppressions().listSuppressions(values.get("cursor"),number(values.get("limit")),
            values.get("sender_id"))),"suppressions","next_cursor");
        Results.protocol(result.items().size() <= (query == null || query.limit() == null ? 50 : query.limit()));
        if (query != null) {
            if (query.senderId() != null) for (Map<String,Object> row : result.items()) Results.protocol(query.senderId().equals(row.get("sender_id")));
        }
        return result;
    }
    public Quote createQuote(QuoteInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey,128);
        return Results.quote(map(api.billing().createQuote(body(Inputs.quote(input),BillingPublicQuoteRequest::fromJson),idempotencyKey)),input);
    }
    public WalletEntriesPage listWalletEntries(WalletEntriesQuery query) { return listWalletEntries(query, null, null); }
    /** One ledger page sorted by {@code sort} ("created_at" or null) in {@code order} ("asc", "desc" or null for newest
     *  first). A cursor only continues the sort and order it was made for. */
    public WalletEntriesPage listWalletEntries(WalletEntriesQuery query, String sort, String order) {
        Map<String,String> v = Inputs.walletEntries(query);
        Inputs.walletSort(sort, order);
        return Results.walletEntries(map(api.billing().listWalletEntries(v.get("cursor"),number(v.get("limit")),order,sort)),query);
    }
    public WalletBalance getWalletBalance() { return Results.wallet(map(api.billing().getWalletBalance())); }
    public Map<String,Object> getCurrentPricing() { return Results.pricing(map(api.billing().getCurrentPricing())); }
    public MediaAsset getMedia(String id) { return Results.media(map(api.messages().getMedia(id))); }
    public MediaAsset createMedia(byte[] bytes, String idempotencyKey) {
        Inputs.visible(idempotencyKey,128);
        MsgmcpException.require(bytes != null && bytes.length > 0 && bytes.length <= 200000);
        return Results.media(map(api.messages().createMedia(List.of(new Multipart.Part("media","image/jpeg",bytes)),idempotencyKey)));
    }
    public Download exportMessages(MessageFilter filter) {
        Map<String,String> v = Inputs.filter(filter);
        return Exports.download(transport,api.messages().exportMessages(v.get("from"),null,null,null,v.get("status"),null,null,
            v.get("to"),v.get("type")),"message-results.xlsx",filter);
    }
    public Download exportWalletEntries(Instant from, Instant until) {
        Map<String,String> values = Inputs.filter(new MessageFilter(from,until,null,null));
        return Exports.download(transport,api.billing().exportWalletEntries(values.get("from"),values.get("to")),
            "wallet-ledger.xlsx",new MessageFilter(from,until,null,null));
    }
    @Override public String toString() { return "MsgmcpClient[credentials=redacted]"; }
}
