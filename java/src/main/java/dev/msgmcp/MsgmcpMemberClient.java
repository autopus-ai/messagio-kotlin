package dev.msgmcp;

import static dev.msgmcp.Models.*;

/**
 * Synchronous member-session client for workspace-scoped routes. A member session is a different
 * credential from the API key, so it is a separate client. Mutations carry the caller's own
 * idempotency key and are never retried here. Families with more than a handful of routes are
 * reached through their own bounded sub-client.
 *
 * <p><b>Beta.</b> The member (console workspace-management) client and its {@code Member*Api}
 * families may change before 1.0 and are outside the SDK's semver stability promise. The API-key
 * client ({@link MsgmcpClient}) is the stable public surface.
 */
public final class MsgmcpMemberClient {
    private final MemberRoutes routes;
    private final MemberReservationsApi reservations;
    private final MemberMessagingApi messaging;
    private final MemberMessageGroupOutcomesApi messageGroupOutcomes;
    private final MemberFinanceApi finance;
    private final MemberSenderApi senders;
    private final MemberTemplateApi templates;
    private final MemberAutomationEventApi automationEvents;
    private final MemberKakaoProfileApi kakaoProfiles;
    private final MemberSupportApi support;
    private final MemberInboxApi inbox;
    private final MemberConsentApi consents;
    private final MemberRechargeApi autoRecharge;
    private final MemberProofApi proofDocuments;
    private final MemberVoucherApi vouchers;
    private final MemberKakaoCatalogApi kakaoCatalog;
    private final MemberKakaoFallbackApi kakaoFallback;
    private final MemberKakaoBroadcastApi kakaoBroadcast;
    private final MemberRcsAdminApi rcsChatbotAdmin;
    private final MemberCashInstrumentApi cashInstruments;
    private final MemberSettlementApi settlement;
    private final MemberRcsSendApi rcsMessages;
    private final MemberRcsAuthorityApi rcsAuthority;
    private final MemberRcsContentApi rcsContent;
    private final MemberRecipientFileApi recipientFiles;
    private final MemberAdChannelApi adChannel;
    private final MemberExperimentApi messagingExperiments;
    private final MemberSenderLimitApi senderNumberLimits;
    private final MemberWebhookApi webhooks;
    private final MemberCrmApi crm;
    private final MemberCrmDataApi crmData;
    private final MemberAutomationFlowApi automationFlows;
    public MsgmcpMemberClient(String memberBaseURL, String sessionToken, String workspaceId) {
        routes = new MemberRoutes(memberBaseURL, sessionToken, workspaceId);
        reservations = new MemberReservationsApi(routes);
        messaging = new MemberMessagingApi(routes);
        messageGroupOutcomes = new MemberMessageGroupOutcomesApi(routes);
        finance = new MemberFinanceApi(routes);
        senders = new MemberSenderApi(routes);
        templates = new MemberTemplateApi(routes);
        automationEvents = new MemberAutomationEventApi(routes);
        kakaoProfiles = new MemberKakaoProfileApi(routes);
        support = new MemberSupportApi(routes);
        inbox = new MemberInboxApi(routes);
        consents = new MemberConsentApi(routes);
        autoRecharge = new MemberRechargeApi(routes);
        proofDocuments = new MemberProofApi(routes);
        vouchers = new MemberVoucherApi(routes);
        kakaoCatalog = new MemberKakaoCatalogApi(routes);
        kakaoFallback = new MemberKakaoFallbackApi(routes);
        kakaoBroadcast = new MemberKakaoBroadcastApi(routes);
        rcsChatbotAdmin = new MemberRcsAdminApi(routes);
        cashInstruments = new MemberCashInstrumentApi(routes);
        settlement = new MemberSettlementApi(routes);
        rcsMessages = new MemberRcsSendApi(routes);
        rcsAuthority = new MemberRcsAuthorityApi(routes);
        rcsContent = new MemberRcsContentApi(routes);
        recipientFiles = new MemberRecipientFileApi(routes);
        adChannel = new MemberAdChannelApi(routes);
        messagingExperiments = new MemberExperimentApi(routes);
        senderNumberLimits = new MemberSenderLimitApi(routes);
        webhooks = new MemberWebhookApi(routes);
        crm = new MemberCrmApi(routes);
        crmData = new MemberCrmDataApi(routes);
        automationFlows = new MemberAutomationFlowApi(routes);
    }
    public MemberReservationsApi reservations() { return reservations; }
    public MemberMessagingApi messaging() { return messaging; }
    /** The rates before an immediate group is accepted and its failure summary afterwards. */
    public MemberMessageGroupOutcomesApi messageGroupOutcomes() { return messageGroupOutcomes; }
    public MemberFinanceApi finance() { return finance; }
    public MemberSenderApi senders() { return senders; }
    public MemberTemplateApi templates() { return templates; }
    public MemberAutomationEventApi automationEvents() { return automationEvents; }
    public MemberKakaoProfileApi kakaoProfiles() { return kakaoProfiles; }
    public MemberSupportApi support() { return support; }
    public MemberInboxApi inbox() { return inbox; }
    public MemberConsentApi consents() { return consents; }
    public MemberRechargeApi autoRecharge() { return autoRecharge; }
    public MemberProofApi proofDocuments() { return proofDocuments; }
    public MemberVoucherApi vouchers() { return vouchers; }
    public MemberKakaoCatalogApi kakaoCatalog() { return kakaoCatalog; }
    public MemberKakaoFallbackApi kakaoFallback() { return kakaoFallback; }
    public MemberKakaoBroadcastApi kakaoBroadcast() { return kakaoBroadcast; }
    public MemberRcsAdminApi rcsChatbotAdmin() { return rcsChatbotAdmin; }
    public MemberCashInstrumentApi cashInstruments() { return cashInstruments; }
    public MemberSettlementApi settlement() { return settlement; }
    /** The one member row that sends on the RCS channel, and the only one that spends money. */
    public MemberRcsSendApi rcsMessages() { return rcsMessages; }
    /** Head 80's brand authority: grants, delegations, revocations and the effective view. */
    public MemberRcsAuthorityApi rcsAuthority() { return rcsAuthority; }
    /** Head 81's auto-reply and brand news content, with its immutable attachment pins. */
    public MemberRcsContentApi rcsContent() { return rcsContent; }
    /** Head 82's recipient file intake and resend restoration. None of it sends. */
    public MemberRecipientFileApi recipientFiles() { return recipientFiles; }
    /**
     * Head 84's advertising channel application and head 87's read of the 080 unsubscribe
     * number. Nothing here sends, nothing uploads, and no PIN is readable anywhere.
     */
    public MemberAdChannelApi adChannel() { return adChannel; }
    /** Head 88's messaging experiments. The analysis is descriptive: there is no winner. */
    public MemberExperimentApi messagingExperiments() { return messagingExperiments; }
    /**
     * Head 93's statutory sender-number limit board and its 소명 심사 request. The counts are
     * summed by 사업자 등록, an exceeded state is its own case of the row type, and the raise is
     * OWNER/ADMIN only. Nothing here registers, retires or approves a number.
     */
    public MemberSenderLimitApi senderNumberLimits() { return senderNumberLimits; }
    /**
     * Head 106's delivery-result webhook endpoints, OWNER/ADMIN only. Deliveries they receive
     * are verified with {@link WebhookSignature#verify}, which needs no client at all.
     */
    public MemberWebhookApi webhooks() { return webhooks; }
    /** Head 108's tags, contact tags and segments with the live count. */
    public MemberCrmApi crm() { return crm; }
    /** Head 108's ingest keys, identity secrets, registries, erasure and settings. */
    public MemberCrmDataApi crmData() { return crmData; }
    /** Head 109's event-triggered workflows and their run history. */
    public MemberAutomationFlowApi automationFlows() { return automationFlows; }
    public PaymentMethodList listPaymentMethods() {
        return MemberResults.paymentMethods(routes.read(routes.v1("/payment-methods")));
    }
    public PaymentMethod promotePaymentMethod(String paymentMethodId, long expectedVersion, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        String url = routes.v1("/payment-methods/" + Inputs.segment(paymentMethodId) + "/promote");
        return MemberResults.paymentMethod(
            routes.mutate(url, "POST", MemberResults.expectedVersionBody(expectedVersion), idempotencyKey, 200),
            paymentMethodId);
    }
    /** Removes one stored instrument. The route answers 204, so there is nothing to project. */
    public void deletePaymentMethod(String paymentMethodId, long expectedVersion, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        routes.remove(routes.v1("/payment-methods/" + Inputs.segment(paymentMethodId)), "DELETE",
            MemberResults.expectedVersionBody(expectedVersion), idempotencyKey);
    }
    /**
     * Reads the caller's own send restriction. Workspace scoped like every other member row -
     * the guard proves membership of the workspace named in the path - and bodyless, because
     * nothing else narrows it: a member may only ask about its own workspace.
     */
    public SendRestriction sendRestriction() {
        return MemberResults.sendRestriction(routes.read(routes.v1("/send-restriction")));
    }
    @Override public String toString() { return "MsgmcpMemberClient[credentials=redacted]"; }
}
