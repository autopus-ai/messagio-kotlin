package dev.msgmcp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberKakaoCatalogModels.*;

/**
 * The member half of the Kakao catalogue family: the provider-owned category catalogue (KKC01),
 * the single shared quick-use group with its account-keyed favourites (KKC02-KKC04), the
 * brand-message template aggregate (KKC05-KKC11) and the workspace-owned image assets
 * (KKC12, KKC13).
 *
 * None of the catalogue is workspace data, and a favourite is keyed by the account and the
 * template alone, so it is visible in every workspace the account belongs to; the workspace in
 * the route is the authority that admits the write. The favourite write is an upsert and its
 * delete is idempotent, so a repeat is the same answer rather than a second effect.
 *
 * No route in this family declares an idempotency key, so none is sent and none is minted: a
 * write whose outcome is uncertain is read back at its version instead.
 *
 * A draft is validated per format before the request is issued. Bytes never cross this client:
 * {@link #declareBrandAssets} carries the caller's own measurement of a file, the server applies
 * the per-format dimension, ratio, count and size rules, and only then calls the vendor image
 * host, which is credential-blocked and mints each URL. There is no byte-carrying route here.
 */
public final class MemberKakaoCatalogApi {
    private static final int BODY_MAX = 65536;
    private final MemberRoutes routes;
    MemberKakaoCatalogApi(MemberRoutes routes) { this.routes = routes; }

    private String kakao(String suffix) { return routes.v1("/kakao" + suffix); }
    private String quickUse() { return kakao("/quick-use-templates"); }
    private String favourite(String templateId) {
        return quickUse() + "/" + Inputs.segment(templateId) + "/favorite";
    }
    private String templates(String profileId) {
        return kakao("/profiles/") + Inputs.segment(profileId) + "/brand-templates";
    }
    private String template(String profileId, String templateId) {
        return templates(profileId) + "/" + Inputs.segment(templateId);
    }

    /** KKC01. The route declares no query, so none is sent. */
    public TemplateCategoryPage kakaoTemplateCategories() {
        return MemberKakaoCatalogResults.categories(routes.read(kakao("/template-categories")));
    }

    /**
     * KKC02. Eligibility is the server's, the keyword match is case-insensitive over the code,
     * display name, vendor template name and content, and the order is updated-then-created
     * descending; none of that is re-sorted here.
     */
    public QuickUsePage kakaoQuickUseTemplates(QuickUseQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        boolean favouritesOnly = false;
        if (query != null) {
            if (query.limit() != null) {
                MsgmcpException.require(query.limit() >= 1 && query.limit() <= 100);
                values.put("limit", Integer.toString(query.limit()));
            }
            if (query.categoryCode() != null) {
                MsgmcpException.require(query.categoryCode().matches("[0-9]{6}"));
                values.put("category_code", query.categoryCode());
            }
            if (query.keyword() != null) {
                Inputs.bytes(query.keyword(), 800, true);
                MsgmcpException.require(query.keyword().length() <= 200);
                values.put("keyword", query.keyword());
            }
            if (query.favouritesOnly() != null) {
                favouritesOnly = query.favouritesOnly();
                values.put("favourites_only", Boolean.toString(favouritesOnly));
            }
        }
        return MemberKakaoCatalogResults.quickUse(
            routes.read(quickUse() + Inputs.query(values)), favouritesOnly);
    }

    /**
     * KKC03: an upsert. The server re-checks that the template is still in the shared group and
     * still eligible, and the answer is the whole favourite id set.
     */
    public FavouriteSet favoriteKakaoQuickUseTemplate(String templateId) {
        return MemberKakaoCatalogResults.favourites(
            routes.accept(favourite(templateId), "PUT", null, null, BODY_MAX, 200).body());
    }

    /** KKC04: an idempotent delete. Unfavouriting what is not favourited is not an error. */
    public FavouriteSet unfavoriteKakaoQuickUseTemplate(String templateId) {
        return MemberKakaoCatalogResults.favourites(
            routes.accept(favourite(templateId), "DELETE", null, null, BODY_MAX, 200).body());
    }

    /** KKC05. The route declares no query, so none is sent. */
    public List<BrandTemplate> listKakaoBrandTemplates(String profileId) {
        return MemberKakaoCatalogResults.templates(
            routes.readArray(templates(profileId)), profileId);
    }

    /** KKC06. The saved template starts in DRAFT: creating one registers nothing. */
    public BrandTemplate createKakaoBrandTemplate(String profileId, BrandDraft draft) {
        return MemberKakaoCatalogResults.template(routes.accept(templates(profileId), "POST",
            MemberKakaoBrandDrafts.write(draft), null, BODY_MAX, 200).body(), profileId);
    }

    /** KKC07. */
    public BrandTemplate kakaoBrandTemplate(String profileId, String templateId) {
        return MemberKakaoCatalogResults.template(
            routes.read(template(profileId, templateId)), profileId);
    }

    /**
     * KKC08: a whole-draft replacement at the caller's expected version, so a concurrent edit is
     * refused by the server rather than overwritten.
     */
    public BrandTemplate updateKakaoBrandTemplate(String profileId, String templateId,
            BrandDraft draft, long expectedVersion) {
        MsgmcpException.require(expectedVersion >= 1 && expectedVersion <= 9007199254740991L);
        Map<String,Object> payload = new LinkedHashMap<>();
        // The draft is validated before it is embedded, so no invalid body reaches the wire.
        payload.put("draft", Json.parse(MemberKakaoBrandDrafts.write(draft)));
        payload.put("expected_version", expectedVersion);
        return MemberKakaoCatalogResults.template(routes.accept(template(profileId, templateId),
            "PUT", Json.write(payload), null, BODY_MAX, 200).body(), profileId);
    }

    /** KKC09: the single delete. The answer counts what was deleted, which is at most one. */
    public DeletionResult deleteKakaoBrandTemplate(String profileId, String templateId) {
        return MemberKakaoCatalogResults.deleted(routes.accept(template(profileId, templateId),
            "DELETE", null, null, BODY_MAX, 200).body());
    }

    /**
     * KKC10: vendor registration at an exact version. Approval arrives out of band, so the
     * answer is PENDING and never an approval, and the vendor template code is
     * credential-blocked.
     */
    public BrandTemplate submitKakaoBrandTemplate(String profileId, String templateId,
            long expectedVersion) {
        return MemberKakaoCatalogResults.template(
            routes.accept(template(profileId, templateId) + "/submission", "POST",
                MemberResults.expectedVersionBody(expectedVersion), null, BODY_MAX, 200).body(),
            profileId);
    }

    /**
     * KKC11: the batch delete, which sits outside the profile path because a batch may span
     * profiles. An identifier the workspace does not own is skipped, not refused, so the answer
     * counts what was deleted rather than what was asked for.
     */
    public DeletionResult deleteKakaoBrandTemplates(List<String> templateIds) {
        MsgmcpException.require(templateIds != null && !templateIds.isEmpty()
            && templateIds.size() <= DELETION_BATCH_MAX
            && new HashSet<>(templateIds).size() == templateIds.size());
        List<Object> ids = new ArrayList<>();
        for (String id : templateIds) {
            // These travel in a body but the server addresses them as identifiers.
            Inputs.segment(id);
            ids.add(id);
        }
        return MemberKakaoCatalogResults.deleted(routes.accept(kakao("/brand-template-deletions"),
            "POST", Json.write(Map.of("template_ids", ids)), null, BODY_MAX, 200).body());
    }

    /** KKC12: the workspace's own image records. A foreign asset is never listed here. */
    public List<Asset> listKakaoBrandAssets() {
        return MemberKakaoCatalogResults.assets(routes.readArray(kakao("/brand-assets")),
            routes.workspace());
    }

    /**
     * KKC13: declares measured images for one format. This is not a byte upload: the caller has
     * measured its own files, the server gates every rule and the credential-blocked vendor
     * host mints each URL. An over-count batch is refused rather than silently truncated.
     */
    public List<Asset> declareKakaoBrandAssets(AssetFormat format, List<AssetUpload> uploads) {
        return MemberKakaoCatalogResults.assets(
            routes.acceptArray(kakao("/brand-assets"), "POST",
                MemberKakaoBrandDrafts.writeUploads(format, uploads), BODY_MAX),
            routes.workspace());
    }
}
