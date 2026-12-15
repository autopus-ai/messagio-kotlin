package dev.msgmcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberKakaoCatalogModels.*;

/**
 * Per-format validation and serialisation of a brand-message draft, applied before the request
 * is issued.
 *
 * What is checked is exactly what the contract states as a rule or a number: which body members
 * each format declares, the component counts, the asset identifier shape and the carousel's
 * header-dependent card counts. What is deliberately not checked is every vendor ceiling -
 * content lengths, coupon bounds, image dimensions, ratios, the upload maximum and the byte
 * ceiling - because each is server-side configuration carrying a vendor value, and a client
 * that guessed one would refuse a draft the server accepts.
 */
final class MemberKakaoBrandDrafts {
    private MemberKakaoBrandDrafts() {}
    private static final String ASSET = "kba_[A-Za-z0-9_-]{16,43}";

    private static void text(String value) {
        MsgmcpException.require(value != null && !value.isEmpty());
        Inputs.bytes(value, 65536, true);
    }

    private static void optional(String value) {
        if (value != null) text(value);
    }

    private static void asset(String value) {
        MsgmcpException.require(value != null && value.matches(ASSET));
    }

    private static Map<String,Object> button(BrandButton row) {
        MsgmcpException.require(row != null);
        text(row.name());
        // The link-type set is closed and owned by the vendor, so only presence is checked.
        text(row.linkType());
        optional(row.linkMobile());
        optional(row.linkPc());
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("name", row.name());
        out.put("link_type", row.linkType());
        if (row.linkMobile() != null) out.put("link_mobile", row.linkMobile());
        if (row.linkPc() != null) out.put("link_pc", row.linkPc());
        return out;
    }

    private static List<Object> buttons(List<BrandButton> rows, int max) {
        if (rows == null) return null;
        MsgmcpException.require(rows.size() <= max);
        List<Object> out = new ArrayList<>();
        for (BrandButton row : rows) out.add(button(row));
        return out;
    }

    private static Map<String,Object> coupon(BrandCoupon row) {
        if (row == null) return null;
        text(row.title());
        text(row.linkType());
        optional(row.description());
        optional(row.linkMobile());
        optional(row.linkPc());
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("title", row.title());
        if (row.description() != null) out.put("description", row.description());
        out.put("link_type", row.linkType());
        if (row.linkMobile() != null) out.put("link_mobile", row.linkMobile());
        if (row.linkPc() != null) out.put("link_pc", row.linkPc());
        return out;
    }

    private static Map<String,Object> item(BrandWideItem row) {
        MsgmcpException.require(row != null);
        text(row.title());
        optional(row.summary());
        asset(row.assetId());
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("title", row.title());
        if (row.summary() != null) out.put("summary", row.summary());
        out.put("asset_id", row.assetId());
        return out;
    }

    private static void bare(BrandBody body, boolean content, boolean image) {
        MsgmcpException.require(body != null);
        MsgmcpException.require(content == (body.content() != null));
        MsgmcpException.require(image == (body.assetId() != null));
        MsgmcpException.require(image == (body.assetName() != null));
    }

    private static Map<String,Object> itemList(BrandBody body) {
        BrandItemList list = body.itemList();
        MsgmcpException.require(list != null && body.carousel() == null);
        bare(body, false, false);
        text(list.header());
        MsgmcpException.require(list.subs() != null && list.subs().size() >= ITEM_LIST_SUB_MIN
            && list.subs().size() <= ITEM_LIST_SUB_MAX);
        List<Object> subs = new ArrayList<>();
        for (BrandWideItem row : list.subs()) subs.add(item(row));
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("header", list.header());
        out.put("main", item(list.main()));
        out.put("subs", subs);
        return out;
    }

    private static Map<String,Object> carousel(BrandBody body) {
        BrandCarousel feed = body.carousel();
        MsgmcpException.require(feed != null && body.itemList() == null
            && body.buttons() == null && body.coupon() == null);
        bare(body, false, false);
        MsgmcpException.require(feed.items() != null && feed.items().size() >= CAROUSEL_ITEM_MIN
            && feed.items().size() <= CAROUSEL_ITEM_MAX);
        optional(feed.tail());
        int headed = 0;
        List<Object> cards = new ArrayList<>();
        for (BrandCarouselItem card : feed.items()) {
            MsgmcpException.require(card != null);
            text(card.content());
            asset(card.assetId());
            Map<String,Object> out = new LinkedHashMap<>();
            if (card.header() != null) {
                text(card.header());
                headed++;
                out.put("header", card.header());
            }
            out.put("content", card.content());
            out.put("asset_id", card.assetId());
            List<Object> rows = buttons(card.buttons(), WIDE_BUTTON_MAX);
            if (rows != null) out.put("buttons", rows);
            Map<String,Object> gift = coupon(card.coupon());
            if (gift != null) out.put("coupon", gift);
            cards.add(out);
        }
        // A feed whose cards carry headers admits at most five; a feed without them needs at
        // least two, because a single headerless card is a plain image message and not a feed.
        MsgmcpException.require(headed > 0
            ? feed.items().size() <= CAROUSEL_HEADERED_MAX
            : feed.items().size() >= CAROUSEL_HEADERLESS_MIN);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("items", cards);
        if (feed.tail() != null) out.put("tail", feed.tail());
        return out;
    }

    /** Validates the draft against its own format and returns the request body. */
    static String write(BrandDraft draft) {
        MsgmcpException.require(draft != null && draft.format() != null);
        text(draft.name());
        BrandBody body = draft.body();
        Map<String,Object> out = new LinkedHashMap<>();
        switch (draft.format()) {
            case TEXT -> {
                bare(body, true, false);
                MsgmcpException.require(body.itemList() == null && body.carousel() == null);
                text(body.content());
                out.put("content", body.content());
                put(out, buttons(body.buttons(), TEXT_BUTTON_MAX), coupon(body.coupon()));
            }
            case IMAGE, WIDE -> {
                bare(body, true, true);
                MsgmcpException.require(body.itemList() == null && body.carousel() == null);
                text(body.content());
                asset(body.assetId());
                text(body.assetName());
                out.put("content", body.content());
                out.put("asset_id", body.assetId());
                out.put("asset_name", body.assetName());
                put(out, buttons(body.buttons(), draft.format() == BrandFormat.IMAGE
                    ? IMAGE_BUTTON_MAX : WIDE_BUTTON_MAX), coupon(body.coupon()));
            }
            case WIDE_ITEM_LIST -> {
                out.put("item_list", itemList(body));
                put(out, buttons(body.buttons(), ITEM_LIST_BUTTON_MAX), coupon(body.coupon()));
            }
            case CAROUSEL_FEED -> out.put("carousel", carousel(body));
        }
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("name", draft.name());
        payload.put("format", draft.format().name());
        payload.put("body", out);
        return Json.write(payload);
    }

    private static void put(Map<String,Object> out, List<Object> rows, Map<String,Object> gift) {
        if (rows != null) out.put("buttons", rows);
        if (gift != null) out.put("coupon", gift);
    }

    /**
     * Validates an asset declaration and returns the request body. Every measurement is the
     * caller's own; no bytes are carried and an over-count batch is refused by the server
     * rather than silently truncated.
     */
    static String writeUploads(AssetFormat format, List<AssetUpload> uploads) {
        MsgmcpException.require(format != null && uploads != null && !uploads.isEmpty());
        List<Object> rows = new ArrayList<>();
        for (AssetUpload upload : uploads) {
            MsgmcpException.require(upload != null);
            text(upload.name());
            MsgmcpException.require("image/jpeg".equals(upload.contentType())
                || "image/png".equals(upload.contentType()));
            MsgmcpException.require(upload.width() >= 1 && upload.height() >= 1
                && upload.byteSize() >= 1);
            Map<String,Object> out = new LinkedHashMap<>();
            out.put("name", upload.name());
            out.put("content_type", upload.contentType());
            out.put("width", upload.width());
            out.put("height", upload.height());
            out.put("byte_size", upload.byteSize());
            rows.add(out);
        }
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("format", format.name());
        payload.put("uploads", rows);
        return Json.write(payload);
    }
}
