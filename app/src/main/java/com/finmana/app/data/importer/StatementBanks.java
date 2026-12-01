package com.finmana.app.data.importer;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Display names and notification packages for supported statement banks. */
public final class StatementBanks {
    private static final Map<String, String> LABELS;
    private static final Map<String, String> PACKAGES;

    static {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("mb", "MB Bank");
        labels.put("bidv", "BIDV");
        labels.put("vcb", "Vietcombank");
        labels.put("tcb", "Techcombank");
        labels.put("vietinbank", "VietinBank");
        labels.put("tpbank", "TPBank");
        labels.put("acb", "ACB");
        labels.put("other", "Khác");
        LABELS = Collections.unmodifiableMap(labels);

        Map<String, String> packages = new LinkedHashMap<>();
        packages.put("mb", "com.mbmobile");
        packages.put("bidv", "com.vnpay.bidv");
        packages.put("vcb", "com.VCB");
        packages.put("tcb", "vn.com.techcombank.bb.app");
        packages.put("vietinbank", "com.vietinbank.ipay");
        packages.put("tpbank", "com.tpb.mb.gprsandroid");
        packages.put("acb", "mobile.acb.com.vn");
        packages.put("other", null);
        PACKAGES = Collections.unmodifiableMap(packages);
    }

    private StatementBanks() {
    }

    public static String label(String bankKey) {
        return LABELS.get(bankKey);
    }

    public static String notificationPackage(String bankKey) {
        return PACKAGES.get(bankKey);
    }

    /** Resolves a counterparty bank name or SWIFT code to the app's display label. */
    public static String labelFromText(String text) {
        String value = TextNorm.norm(text);
        if (value.isEmpty()) return "";
        if (value.contains("mscbvnvx") || value.contains("mbbank")
                || value.contains("mb bank") || value.equals("mb")
                || value.contains("quan doi")) return "MB Bank";
        if (value.contains("bidvvnvx") || value.contains("bidv")
                || value.contains("dau tu va phat trien")) return "BIDV";
        if (value.contains("bftvvnvx") || value.contains("vietcombank")
                || value.startsWith("vcb") || value.contains("ngoai thuong")) {
            return "Vietcombank";
        }
        if (value.contains("vtcbvnvx") || value.contains("techcombank")
                || value.equals("tcb") || value.contains("ky thuong")) return "Techcombank";
        if (value.contains("icbvvnvx") || value.contains("vietinbank")
                || value.contains("cong thuong")) return "VietinBank";
        if (value.contains("tpbvvnvx") || value.contains("tpbank")
                || value.equals("tpb") || value.contains("tien phong")) return "TPBank";
        if (value.contains("asckvnvx") || value.equals("acb")
                || value.contains("a chau")) return "ACB";
        if (value.contains("momo")) return "MoMo";
        if (value.contains("vpbank") || value.contains("vpb")) return "VPBank";
        return "";
    }

    /** True only for another supported bank, never for arbitrary transaction sources. */
    public static boolean isDifferentBankSource(String sourcePackage, String bankKey) {
        if (sourcePackage == null || sourcePackage.isEmpty()) return false;
        for (String otherKey : LABELS.keySet()) {
            if ("other".equals(otherKey) || otherKey.equals(bankKey)) continue;
            String notificationPackage = notificationPackage(otherKey);
            if (sourcePackage.equals("statement." + otherKey)
                    || sourcePackage.equals(notificationPackage)) return true;
        }
        return false;
    }
}
