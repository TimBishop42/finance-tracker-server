package com.bishop.FinanceTracker.util;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cleans the verbose transaction descriptions the bank (CommBank) has exported since
 * ~Sep 2026, e.g.
 *
 * <pre>
 * BACKBLAZE INC - Visa Purchase - Receipt 149228Foreign Currency Amount: USD 5.95In BACKBLAZE.CO Date 26 Oct 2026 Card 420274xxxxxx3731
 * </pre>
 *
 * down to the merchant ({@code BACKBLAZE INC}). The extra receipt / date / card /
 * FX text made every charge unique, so recurring detection could never group them.
 *
 * <p>Deliberately conservative — it only rewrites a description when:
 * <ul>
 *   <li>it contains a bank {@code Receipt <digits>} marker (older descriptions such as
 *       {@code TST* IX CAFE - BROOKLYN} have none and are returned unchanged), and</li>
 *   <li>a later {@code " - "} segment is a known payment channel ({@code Visa Purchase},
 *       {@code Direct Debit}, {@code Osko Payment to …}, …) or starts with {@code Receipt}.</li>
 * </ul>
 * Everything before that segment is kept verbatim (multi-part merchants such as
 * {@code SP NAKIE - AUSTRALIA} survive). If anything looks off, the input is returned
 * unchanged rather than risk dropping meaningful text. The original is always kept by
 * callers in {@code raw_description}.
 */
public final class BankDescriptorParser {

    private BankDescriptorParser() {
    }

    /** A bank receipt marker — the gate for every rewrite. */
    private static final Pattern RECEIPT_MARKER = Pattern.compile("(?i)\\breceipt\\s*\\d");

    /** A segment that starts the bank's trailing metadata. */
    private static final Pattern RECEIPT_SEGMENT = Pattern.compile("(?i)^receipt\\b.*");

    /** Payment-channel segments the bank inserts between merchant and receipt. */
    private static final Pattern CHANNEL_SEGMENT = Pattern.compile(
            "(?i)^(?:visa purchase|visa refund|mastercard purchase|mastercard refund|eftpos purchase|eftpos refund"
                    + "|direct debit|direct credit|osko payment(?:\\s+to\\s+.*)?|bpay bill payment|internal transfer"
                    + "|salary deposit|deposit|funds transfer|atm withdrawal|cash withdrawal"
                    + "|transfer to\\s+.+|transfer from\\s+.+)$");

    private static final Pattern TRANSFER_TO = Pattern.compile("(?i)^transfer (?:to|from)\\s+.+$");
    private static final Pattern BPAY_CHANNEL = Pattern.compile("(?i)^bpay bill payment$");
    /** "Receipt 263966 To CENTRAL COAST COUNC 04964037" → biller "CENTRAL COAST COUNC". */
    private static final Pattern BPAY_BILLER = Pattern.compile("(?i)^receipt\\s*\\d+\\s+to\\s+(.*?[a-z].*?)\\s+\\d+\\s*$");
    private static final Pattern REFERENCE_ONLY = Pattern.compile("^[0-9\\s]+$");
    private static final Pattern SEGMENT_SPLIT = Pattern.compile("\\s+-\\s+");
    private static final Pattern FOREIGN_AMOUNT = Pattern.compile(
            "(?i)foreign currency amount:\\s*([a-z]{3})\\s*([0-9]+(?:\\.[0-9]+)?)");

    /** Foreign-currency amount parsed from a description (e.g. USD 5.95). */
    public record ForeignAmount(String currency, BigDecimal amount) {
    }

    /**
     * The merchant part of a bank description, or the (lightly tidied) input when it
     * isn't in the verbose bank format. Never returns blank for non-blank input.
     */
    public static String cleanMerchant(String description) {
        if (description == null) {
            return null;
        }
        String s = tidy(description);
        if (s.isEmpty() || !RECEIPT_MARKER.matcher(s).find()) {
            return s.isEmpty() ? description.trim() : s;
        }

        String[] segs = SEGMENT_SPLIT.split(s);
        int cut = -1;
        for (int i = 1; i < segs.length; i++) {
            String seg = segs[i].trim();
            if (CHANNEL_SEGMENT.matcher(seg).matches() || RECEIPT_SEGMENT.matcher(seg).matches()) {
                cut = i;
                break;
            }
        }
        if (cut <= 0) {
            return s; // receipt present but no recognisable structure — leave it alone
        }

        String merchant = String.join(" - ", java.util.Arrays.copyOfRange(segs, 0, cut)).trim();
        String channel = segs[cut].trim();

        // "2026195 - Transfer to Atomic PVC Fencing - Receipt …": the prefix is just a reference.
        if (REFERENCE_ONLY.matcher(merchant).matches() && TRANSFER_TO.matcher(channel).matches()) {
            merchant = channel;
        }

        // BPAY: the payee is only in the receipt segment ("water - BPAY Bill Payment - Receipt 263966 To CENTRAL COAST COUNC 04964037").
        if (BPAY_CHANNEL.matcher(channel).matches() && cut + 1 < segs.length) {
            Matcher m = BPAY_BILLER.matcher(segs[cut + 1].trim());
            if (m.matches()) {
                String biller = m.group(1).trim();
                if (!merchant.toLowerCase().contains(biller.toLowerCase())) {
                    merchant = merchant.isEmpty() ? biller : merchant + " - " + biller;
                }
            }
        }

        return merchant.isBlank() || REFERENCE_ONLY.matcher(merchant).matches() ? s : merchant;
    }

    /** True when {@link #cleanMerchant} would change the description (beyond whitespace/quotes/entities). */
    public static boolean isVerbose(String description) {
        if (description == null) {
            return false;
        }
        return !cleanMerchant(description).equals(tidy(description));
    }

    /** The foreign-currency amount the bank recorded, if any (a strong hint of an overseas subscription). */
    public static Optional<ForeignAmount> foreignAmount(String description) {
        if (description == null) {
            return Optional.empty();
        }
        Matcher m = FOREIGN_AMOUNT.matcher(description);
        if (!m.find()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new ForeignAmount(m.group(1).toUpperCase(), new BigDecimal(m.group(2))));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Trim, drop wrapping quotes the CSV export sometimes leaves, and decode (possibly doubled) {@code &amp;}. */
    private static String tidy(String description) {
        String s = description.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).trim();
        }
        String prev;
        do {
            prev = s;
            s = s.replace("&amp;", "&");
        } while (!s.equals(prev));
        return s;
    }
}
