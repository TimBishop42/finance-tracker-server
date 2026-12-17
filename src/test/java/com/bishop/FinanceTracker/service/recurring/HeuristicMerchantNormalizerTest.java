package com.bishop.FinanceTracker.service.recurring;

import com.bishop.FinanceTracker.model.recurring.NormalizedMerchant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeuristicMerchantNormalizerTest {

    private final HeuristicMerchantNormalizer normalizer = new HeuristicMerchantNormalizer();

    private String key(String raw) {
        return normalizer.normalize(raw).key();
    }

    @Test
    void collapsesProcessorPrefixDomainAndCaseToOneKey() {
        String expected = key("Netflix");
        assertEquals(expected, key("NETFLIX.COM"));
        assertEquals(expected, key("SQ *NETFLIX"));
        assertEquals(expected, key("  netflix  "));
        assertEquals("NETFLIX", expected);
    }

    @Test
    void stripsStoreNumbersDatesAndCardTails() {
        assertEquals("WOOLWORTHS", key("WOOLWORTHS 4001"));
        assertEquals("WOOLWORTHS", key("WOOLWORTHS 12/03 XXXX1234"));
    }

    @Test
    void stripsBankingPrefixes() {
        assertEquals("SPOTIFY", key("DIRECT DEBIT SPOTIFY"));
        assertEquals("SPOTIFY", key("VISA PURCHASE SPOTIFY"));
    }

    @Test
    void stripsCompanySuffixes() {
        assertEquals(key("ACME"), key("ACME PTY LTD"));
        assertEquals(key("ACME"), key("Acme Limited"));
    }

    @Test
    void producesDisplayName() {
        NormalizedMerchant nm = normalizer.normalize("SQ *NETFLIX.COM");
        assertEquals("Netflix", nm.displayName());
    }

    @Test
    void blankInputYieldsBlankKey() {
        assertTrue(key("").isBlank());
        assertTrue(key(null).isBlank());
    }

    @Test
    void groupsVerboseBankDescriptorsAcrossMonthsAndAmounts() {
        // Backblaze before and after the Sep 2026 CommBank export-format change: one merchant, one key.
        String before = key("BACKBLAZE INC");
        assertEquals(before, key("BACKBLAZE INC - Visa Purchase - Receipt 149228Foreign Currency Amount: USD 5.95In BACKBLAZE.CO Date 26 Oct 2026 Card 420274xxxxxx3731"));
        assertEquals(before, key("BACKBLAZE INC - Visa Purchase - Receipt 105004Foreign Currency Amount: USD 6.2In BACKBLAZE.CO Date 26 Nov 2026 Card 420274xxxxxx3731"));
        assertEquals("BACKBLAZE", before);
    }

    @Test
    void verboseDirectDebitKeepsMerchantOnly() {
        assertEquals(key("Guardian Childca"),
                key("Guardian Childca - Direct Debit - Receipt 105684 A00NXYYQ0EL6"));
    }
}
