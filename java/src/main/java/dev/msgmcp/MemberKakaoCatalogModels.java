package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public types for the member half of the Kakao catalogue family (KKC01-KKC13): the
 * provider-owned category catalogue, the single shared quick-use group with its account-keyed
 * favourites, the brand-message template aggregate and the workspace-owned image assets.
 *
 * Two absences are values here rather than inferences. {@link TemplateCategoryPage#populated()}
 * is false while no credential has synced the catalogue, which is a different state from a
 * synced catalogue holding no row: in the first state a template's category is not gated at
 * all. {@link QuickUsePage#groupConfigured()} is false while the shared vendor group identifier
 * is unset, which is a different state from a configured group with no eligible template.
 * Neither is derived from an empty list.
 *
 * A favourite is keyed by the account and the template alone. It is not workspace data, so
 * favouriting in one workspace is visible in every workspace the account belongs to; the
 * workspace in the route is the authority that admits the write.
 *
 * Bytes never cross this client. The vendor image host is a separate server behind the CJ
 * credential and it mints every asset URL, so {@link AssetUpload} is the caller's own
 * measurement of a file and there is no byte-carrying route to expose.
 *
 * An absent optional member is null. Nothing here is defaulted, and every vendor ceiling
 * (content lengths, coupon bounds, image dimensions, ratios, the upload maximum and the byte
 * ceiling) is server-side configuration this client does not restate.
 */
public final class MemberKakaoCatalogModels {
    private MemberKakaoCatalogModels() {}

    /** The provider's unclassified default. There is no category tree. */
    public static final String UNCLASSIFIED_CATEGORY_CODE = "999999";

    /** The component counts the contract states as numbers; they are adopted rules. */
    public static final int TEXT_BUTTON_MAX = 5;
    public static final int IMAGE_BUTTON_MAX = 5;
    public static final int WIDE_BUTTON_MAX = 2;
    public static final int ITEM_LIST_BUTTON_MAX = 2;
    public static final int ITEM_LIST_SUB_MIN = 2;
    public static final int ITEM_LIST_SUB_MAX = 3;
    public static final int CAROUSEL_ITEM_MIN = 1;
    public static final int CAROUSEL_ITEM_MAX = 6;
    public static final int CAROUSEL_HEADERED_MAX = 5;
    public static final int CAROUSEL_HEADERLESS_MIN = 2;
    /** The declared batch ceiling of the brand-template deletion. */
    public static final int DELETION_BATCH_MAX = 100;

    /**
     * One normalised catalogue row. The group name, the inclusion and the exclusion default to
     * empty because the vendor does not carry them; grouping is that group name plus the
     * six-digit hierarchical code.
     */
    public record TemplateCategory(String code, String name, String groupName, String inclusion,
        String exclusion) {}

    /** The catalogue read, carrying the unsynced-versus-empty distinction as a field. */
    public record TemplateCategoryPage(boolean populated, List<TemplateCategory> categories) {}

    /**
     * The quick-use narrowing. Eligibility is not part of it: an ineligible template is never
     * returned whatever is asked for. A null member is simply not sent.
     */
    public record QuickUseQuery(Integer limit, String categoryCode, String keyword,
        Boolean favouritesOnly) {}

    /** One row of the single shared vendor group. It is catalogue data, not workspace data. */
    public record QuickUseTemplate(String id, String templateCode, String displayName,
        String vendorTemplateName, String content, String categoryCode, Instant updatedAt,
        Instant createdAt, boolean favourite) {}

    /** The quick-use read, carrying the unconfigured-group state as a field. */
    public record QuickUsePage(boolean groupConfigured, List<QuickUseTemplate> templates,
        List<String> favouriteIds) {}

    /** The answer of both the favourite write and its idempotent delete. */
    public record FavouriteSet(List<String> favouriteIds) {}

    /** The closed set of brand-message shapes. */
    public enum BrandFormat { TEXT, IMAGE, WIDE, WIDE_ITEM_LIST, CAROUSEL_FEED }

    /** The template's own lifecycle. Approval arrives out of band from the vendor. */
    public enum BrandStatus { DRAFT, PENDING, APPROVED, REJECTED, DELETED }

    /**
     * One message button. The link-type set is closed and owned by the vendor, so it is
     * configuration with no local default: a non-empty type is required and the set is never
     * enumerated here.
     */
    public record BrandButton(String name, String linkType, String linkMobile, String linkPc) {}

    /** The optional coupon component. */
    public record BrandCoupon(String title, String description, String linkType,
        String linkMobile, String linkPc) {}

    /** One row of the wide item list: the single main item or one of its sub-items. */
    public record BrandWideItem(String title, String summary, String assetId) {}

    /** A header, exactly one main item and two or three sub-items. */
    public record BrandItemList(String header, BrandWideItem main, List<BrandWideItem> subs) {}

    /** One carousel card. A header on any card changes how many cards the feed may carry. */
    public record BrandCarouselItem(String header, String content, String assetId,
        List<BrandButton> buttons, BrandCoupon coupon) {}

    /** The carousel feed with its optional tail card. */
    public record BrandCarousel(List<BrandCarouselItem> items, String tail) {}

    /**
     * The body. Only the members the format declares may be present: a text template carrying
     * an image would be saved as text and sent as something else, so it is refused locally.
     */
    public record BrandBody(String content, String assetId, String assetName,
        List<BrandButton> buttons, BrandCoupon coupon, BrandItemList itemList,
        BrandCarousel carousel) {
        /** A text body: bound content, up to five buttons, no image. */
        public static BrandBody text(String content, List<BrandButton> buttons, BrandCoupon coupon) {
            return new BrandBody(content, null, null, buttons, coupon, null, null);
        }
        /** An image or wide body: content, exactly one owned asset and its name. */
        public static BrandBody image(String content, String assetId, String assetName,
                List<BrandButton> buttons, BrandCoupon coupon) {
            return new BrandBody(content, assetId, assetName, buttons, coupon, null, null);
        }
        /** A wide item list body. It carries no content and no top-level asset of its own. */
        public static BrandBody list(BrandItemList itemList, List<BrandButton> buttons,
                BrandCoupon coupon) {
            return new BrandBody(null, null, null, buttons, coupon, itemList, null);
        }
        /** A carousel body. Buttons and coupons live on the cards, never beside them. */
        public static BrandBody feed(BrandCarousel carousel) {
            return new BrandBody(null, null, null, null, null, null, carousel);
        }
    }

    /** A save request. The format decides which body members are admitted. */
    public record BrandDraft(String name, BrandFormat format, BrandBody body) {}

    /**
     * The stored aggregate. {@code vendorCode} is null until the credential-blocked vendor
     * registration mints one, and a saved body keeps its variable placeholders verbatim:
     * substitution happens at send and nothing here renders one.
     */
    public record BrandTemplate(String id, String workspaceId, String profileId, String name,
        BrandFormat format, BrandBody body, BrandStatus status, String vendorCode, long version,
        Instant createdAt, Instant updatedAt) {}

    /** What a deletion actually deleted, which is not necessarily what was asked for. */
    public record DeletionResult(long deleted) {}

    /** The formats that own an image, and therefore the formats an asset may be declared for. */
    public enum AssetFormat { IMAGE, WIDE, WIDE_ITEM_LIST, CAROUSEL_FEED }

    /**
     * One image measurement. The caller has already measured its own file; the server applies
     * the per-format dimension, ratio, count and size rules and then calls the vendor host.
     */
    public record AssetUpload(String name, String contentType, long width, long height,
        long byteSize) {}

    /** A stored, workspace-owned image record. A foreign asset is refused by the server. */
    public record Asset(String id, String workspaceId, AssetFormat format, long width, long height,
        long byteSize, String contentType, String url, Instant createdAt) {}
}
