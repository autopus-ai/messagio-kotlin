package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberKakaoCatalogModels.*;

/**
 * Projections for the Kakao catalogue family. An undeclared field is ignored (except in a brand
 * template body, which is closed); a missing required one or a value outside its declared shape
 * is a protocol failure rather than a partly understood value.
 *
 * The two state flags are read, never derived: a page that claims to be unpopulated while
 * carrying rows, or to have no configured shared group while carrying its templates, is
 * describing neither state and is refused.
 */
final class MemberKakaoCatalogResults {
    private MemberKakaoCatalogResults() {}
    private static final Set<String> CATEGORY = Set.of("code", "name", "group_name", "inclusion",
        "exclusion");
    private static final Set<String> QUICK_USE = Set.of("id", "template_code", "display_name",
        "vendor_template_name", "content", "category_code", "updated_at", "created_at",
        "favourite");
    private static final Set<String> TEMPLATE_REQUIRED = Set.of("id", "workspace_id",
        "profile_id", "name", "format", "body", "status", "version");
    private static final Set<String> TEMPLATE_FIELDS = Set.of("id", "workspace_id", "profile_id",
        "name", "format", "body", "status", "version", "vendor_code", "created_at", "updated_at");
    private static final Set<String> BODY_FIELDS = Set.of("content", "asset_id", "asset_name",
        "buttons", "coupon", "item_list", "carousel");
    private static final Set<String> ASSET_REQUIRED = Set.of("id", "workspace_id", "format",
        "width", "height", "byte_size", "content_type", "url");
    private static final Set<String> ASSET_FIELDS = Set.of("id", "workspace_id", "format",
        "width", "height", "byte_size", "content_type", "url", "created_at");
    private static final String ASSET_ID = "kba_[A-Za-z0-9_-]{16,43}";

    private static void fields(Map<String,Object> m, Set<String> required, Set<String> declared) {
        Results.protocol(m.keySet().containsAll(required));
    }

    /**
     * A brand template body is authored content the server stores verbatim, so it stays closed:
     * a member this client cannot describe is refused rather than dropped, because a later update
     * would otherwise write the body back without it.
     */
    private static void closed(Map<String,Object> m, Set<String> required, Set<String> declared) {
        Results.protocol(m.keySet().containsAll(required) && declared.containsAll(m.keySet()));
    }

    private static boolean flag(Map<String,Object> m, String key) {
        Results.protocol(m.get(key) instanceof Boolean);
        return (Boolean) m.get(key);
    }

    /** An empty collection may arrive as a null array; that is the same absence as an empty one. */
    private static List<?> rows(Object value) {
        Results.protocol(value == null || value instanceof List<?>);
        return value == null ? List.of() : (List<?>) value;
    }

    private static String optionalString(Map<String,Object> m, String key) {
        Object value = m.get(key);
        if (value == null) return null;
        Results.protocol(value instanceof String && !((String) value).isEmpty());
        return (String) value;
    }

    private static Instant optionalInstant(Map<String,Object> m, String key) {
        Object value = m.get(key);
        if (value == null) return null;
        Results.protocol(value instanceof String);
        return Results.timestamp((String) value);
    }

    static TemplateCategoryPage categories(Map<String,Object> m) {
        fields(m, Set.of("populated", "categories"), Set.of("populated", "categories"));
        List<TemplateCategory> categories = new ArrayList<>();
        for (Object row : rows(m.get("categories"))) {
            Map<String,Object> item = Json.object(row);
            Results.protocol(item.keySet().containsAll(CATEGORY));
            String code = Json.string(item, "code");
            Results.protocol(code.matches("[0-9]{6}"));
            categories.add(new TemplateCategory(code, Json.string(item, "name"),
                Json.string(item, "group_name"), Json.string(item, "inclusion"),
                Json.string(item, "exclusion")));
        }
        boolean populated = flag(m, "populated");
        // A catalogue that claims to be populated while holding no row, or the reverse,
        // describes neither the unsynced nor the synced-empty state.
        Results.protocol(populated == !categories.isEmpty());
        return new TemplateCategoryPage(populated, List.copyOf(categories));
    }

    private static List<String> favouriteIds(Object value) {
        List<String> ids = new ArrayList<>();
        for (Object row : rows(value)) {
            Results.protocol(row instanceof String && MemberResults.identifier((String) row));
            ids.add((String) row);
        }
        Results.protocol(new HashSet<>(ids).size() == ids.size());
        return List.copyOf(ids);
    }

    static QuickUsePage quickUse(Map<String,Object> m, boolean favouritesOnly) {
        fields(m, Set.of("group_configured", "templates", "favourite_ids"),
            Set.of("group_configured", "templates", "favourite_ids"));
        boolean configured = flag(m, "group_configured");
        List<String> ids = favouriteIds(m.get("favourite_ids"));
        List<QuickUseTemplate> templates = new ArrayList<>();
        for (Object row : rows(m.get("templates"))) {
            Map<String,Object> item = Json.object(row);
            Results.protocol(item.keySet().containsAll(QUICK_USE));
            String id = Json.string(item, "id");
            Results.protocol(MemberResults.identifier(id));
            boolean favourite = flag(item, "favourite");
            // The row flag and the set must agree, and a favourites-only read that returned an
            // unfavourited row ignored the filter it was given.
            Results.protocol(favourite == ids.contains(id) && (!favouritesOnly || favourite));
            templates.add(new QuickUseTemplate(id, Json.string(item, "template_code"),
                Json.string(item, "display_name"), Json.string(item, "vendor_template_name"),
                Json.string(item, "content"), Json.string(item, "category_code"),
                Results.timestamp(Json.string(item, "updated_at")),
                Results.timestamp(Json.string(item, "created_at")), favourite));
        }
        // An unconfigured shared group has no rows to answer with.
        Results.protocol(configured || templates.isEmpty());
        return new QuickUsePage(configured, List.copyOf(templates), ids);
    }

    static FavouriteSet favourites(Map<String,Object> m) {
        fields(m, Set.of("favourite_ids"), Set.of("favourite_ids"));
        return new FavouriteSet(favouriteIds(m.get("favourite_ids")));
    }

    private static BrandButton button(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("name", "link_type"),
            Set.of("name", "link_type", "link_mobile", "link_pc"));
        return new BrandButton(Json.string(m, "name"), Json.string(m, "link_type"),
            optionalString(m, "link_mobile"), optionalString(m, "link_pc"));
    }

    private static BrandCoupon coupon(Object value) {
        if (value == null) return null;
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("title", "link_type"),
            Set.of("title", "description", "link_type", "link_mobile", "link_pc"));
        return new BrandCoupon(Json.string(m, "title"), optionalString(m, "description"),
            Json.string(m, "link_type"), optionalString(m, "link_mobile"),
            optionalString(m, "link_pc"));
    }

    private static BrandWideItem item(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("title", "asset_id"), Set.of("title", "summary", "asset_id"));
        String asset = Json.string(m, "asset_id");
        Results.protocol(asset.matches(ASSET_ID));
        return new BrandWideItem(Json.string(m, "title"), optionalString(m, "summary"), asset);
    }

    private static List<BrandButton> buttons(Object value) {
        if (value == null) return null;
        List<BrandButton> out = new ArrayList<>();
        for (Object row : rows(value)) out.add(button(row));
        return List.copyOf(out);
    }

    private static BrandBody body(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of(), BODY_FIELDS);
        String asset = optionalString(m, "asset_id");
        if (asset != null) Results.protocol(asset.matches(ASSET_ID));
        BrandItemList list = null;
        if (m.get("item_list") != null) {
            Map<String,Object> row = Json.object(m.get("item_list"));
            Results.protocol(row.keySet().equals(Set.of("header", "main", "subs")));
            List<BrandWideItem> subs = new ArrayList<>();
            for (Object sub : rows(row.get("subs"))) subs.add(item(sub));
            list = new BrandItemList(Json.string(row, "header"), item(row.get("main")),
                List.copyOf(subs));
        }
        BrandCarousel feed = null;
        if (m.get("carousel") != null) {
            Map<String,Object> row = Json.object(m.get("carousel"));
            closed(row, Set.of("items"), Set.of("items", "tail"));
            List<BrandCarouselItem> cards = new ArrayList<>();
            for (Object card : rows(row.get("items"))) {
                Map<String,Object> item = Json.object(card);
                closed(item, Set.of("content", "asset_id"),
                    Set.of("header", "content", "asset_id", "buttons", "coupon"));
                String cardAsset = Json.string(item, "asset_id");
                Results.protocol(cardAsset.matches(ASSET_ID));
                cards.add(new BrandCarouselItem(optionalString(item, "header"),
                    Json.string(item, "content"), cardAsset, buttons(item.get("buttons")),
                    coupon(item.get("coupon"))));
            }
            feed = new BrandCarousel(List.copyOf(cards), optionalString(row, "tail"));
        }
        return new BrandBody(optionalString(m, "content"), asset, optionalString(m, "asset_name"),
            buttons(m.get("buttons")), coupon(m.get("coupon")), list, feed);
    }

    static BrandTemplate template(Map<String,Object> m, String profileId) {
        fields(m, TEMPLATE_REQUIRED, TEMPLATE_FIELDS);
        String id = Json.string(m, "id");
        String workspace = Json.string(m, "workspace_id");
        String profile = Json.string(m, "profile_id");
        Results.protocol(MemberResults.identifier(id) && MemberResults.identifier(workspace)
            && MemberResults.identifier(profile)
            && (profileId == null || profile.equals(profileId)));
        long version = Json.number(m, "version");
        Results.protocol(version >= 1);
        BrandFormat format;
        BrandStatus status;
        try {
            format = BrandFormat.valueOf(Json.string(m, "format"));
            status = BrandStatus.valueOf(Json.string(m, "status"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        return new BrandTemplate(id, workspace, profile, Json.string(m, "name"), format,
            body(m.get("body")), status, optionalString(m, "vendor_code"), version,
            optionalInstant(m, "created_at"), optionalInstant(m, "updated_at"));
    }

    static List<BrandTemplate> templates(List<Object> value, String profileId) {
        List<BrandTemplate> out = new ArrayList<>();
        for (Object row : rows(value)) out.add(template(Json.object(row), profileId));
        return List.copyOf(out);
    }

    static DeletionResult deleted(Map<String,Object> m) {
        fields(m, Set.of("deleted"), Set.of("deleted"));
        long count = Json.number(m, "deleted");
        Results.protocol(count >= 0);
        return new DeletionResult(count);
    }

    static List<Asset> assets(List<Object> value, String workspaceId) {
        List<Asset> out = new ArrayList<>();
        for (Object row : rows(value)) {
            Map<String,Object> m = Json.object(row);
            fields(m, ASSET_REQUIRED, ASSET_FIELDS);
            String id = Json.string(m, "id");
            String workspace = Json.string(m, "workspace_id");
            String type = Json.string(m, "content_type");
            // An asset is workspace-owned; a foreign row would be another workspace's image.
            Results.protocol(id.matches(ASSET_ID) && workspace.equals(workspaceId)
                && (type.equals("image/jpeg") || type.equals("image/png")));
            AssetFormat format;
            try {
                format = AssetFormat.valueOf(Json.string(m, "format"));
            } catch (IllegalArgumentException e) {
                throw MsgmcpException.protocol();
            }
            long width = Json.number(m, "width");
            long height = Json.number(m, "height");
            long size = Json.number(m, "byte_size");
            Results.protocol(width >= 1 && height >= 1 && size >= 1);
            out.add(new Asset(id, workspace, format, width, height, size, type,
                Json.string(m, "url"), optionalInstant(m, "created_at")));
        }
        return List.copyOf(out);
    }
}
