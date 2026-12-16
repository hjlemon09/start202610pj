package com.sapcommerce.occ;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Extensions that SAP documentation describes as OCC (REST web services) extensions, OCC AddOns or their templates.
 * An extension listed here is classified OCC_OFFICIAL.
 * <p>
 * To add one, put a row with the SAP Help URL that describes it, and add it to the table in README.md too.
 * The URLs are the sources of migration/occ_api/occ-resource-identification.md and
 * migration/occ_api/composable-storefront-extensions.md.
 */
public final class OfficialOccExtensions {

    /** One documented extension. */
    public record Entry(String name, String role, boolean deprecated, String source) {
    }

    static final String O1 = "https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8ef2d8d7baf1443dbed3affb49606adf.html";
    static final String O2 = "https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/4a4f5d0d120340fc837106e68b894d74.html";
    static final String O3 = "https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c187271866910149a22ac90eadaa3ad.html";
    static final String O4 = "https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8b96a80f8669101482d4f3c1e27b4eb6.html";
    static final String S02 = "https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html";
    static final String S09 = "https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html";
    static final String S11 = "https://help.sap.com/docs/PRODUCT_ID/7e47d40a176d48ba914b50957d003804/bb335304972d47a2857b941741d3a3d3.html?locale=en-US&state=PRODUCTION&version=v2211";
    static final String S13 = "https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7ecc65667bf34f19a2d4917fc18642f7.html";

    private static final Entry[] TABLE = {
            new Entry("commercewebservices", "Exposes part of the Commerce Facades as REST web services (OCC)", false, O1),
            new Entry("commercewebservicescommons", "OCC common: cache control, data mapping, errors, DTO beans and mappers", false, O3),
            new Entry("yocc", "Template for OCC extensions", false, O1),
            new Entry("cmsocc", "OCC for CMS pages and components", false, S09),
            new Entry("b2bocc", "OCC for B2B features", false, S02),
            new Entry("acceleratorocc", "Accelerator-related OCC (for example payment)", false, S11),
            new Entry("customerticketingocc", "OCC for customer ticketing (customer service)", false, S13),
            new Entry("ycommercewebservices", "Template extension of AddOn-based OCC v2", true, O3),
            new Entry("ycommercewebservicestest", "Test extension of AddOn-based OCC v2", true, O3),
            new Entry("yoccaddon", "Template for OCC AddOns (AddOn-based OCC v2)", true, O4),
            new Entry("acceleratorwebservicesaddon", "OCC AddOn (AddOn-based OCC v2)", true, O2),
            new Entry("cmsoccaddon", "OCC AddOn (AddOn-based OCC v2)", true, O2),
            new Entry("b2boccaddon", "OCC AddOn (AddOn-based OCC v2)", true, O2),
            new Entry("consignmenttrackingoccaddon", "OCC AddOn (AddOn-based OCC v2)", true, O2),
            new Entry("savedorderformsoccaddon", "OCC AddOn (AddOn-based OCC v2)", true, O2),
            new Entry("occ-addon-converter", "Converter for OCC AddOns (AddOn-based OCC v2)", true, O2),
    };

    /** name -&gt; entry, in table order. */
    public static final Map<String, Entry> ENTRIES;

    static {
        Map<String, Entry> map = new LinkedHashMap<>();
        for (Entry e : TABLE) map.put(e.name(), e);
        ENTRIES = Collections.unmodifiableMap(map);
    }

    private OfficialOccExtensions() {
    }

    /** The documented entry of an extension name, or null. */
    public static Entry find(String name) {
        return name == null ? null : ENTRIES.get(name);
    }
}
