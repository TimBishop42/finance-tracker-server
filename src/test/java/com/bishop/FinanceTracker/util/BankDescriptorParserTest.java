package com.bishop.FinanceTracker.util;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Real descriptions from the transactions table (Sep–Nov 2026 CommBank format + older formats). */
class BankDescriptorParserTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            BACKBLAZE INC - Visa Purchase - Receipt 149228Foreign Currency Amount: USD 5.95In BACKBLAZE.CO Date 26 Oct 2026 Card 420274xxxxxx3731 | BACKBLAZE INC
            UBER *TRIP HELP.UBER.COM - Visa Purchase - Receipt 156573In Sydney Date 28 Nov 2026 Card 420274xxxxxx3731 | UBER *TRIP HELP.UBER.COM
            KPAY*THE DELI BILGOLA - Visa Purchase - Receipt 156571In BILGOLA PLAT Date 29 Nov 2026 Card 420274xxxxxx3731 | KPAY*THE DELI BILGOLA
            SP NAKIE - AUSTRALIA - Visa Purchase - Receipt 172939In BRISBANE Date 12 Nov 2026 Card 420274xxxxxx3731 | SP NAKIE - AUSTRALIA
            TST* 61122 - COMPASS - CA - Visa Purchase - Receipt 191875Foreign Currency Amount: USD 20.93In BROOKLYN Date 25 Apr 2026 Card 420274xxxxxx3731 | TST* 61122 - COMPASS - CA
            BUNNINGS 338000 - Visa Refund - Receipt 174226 In UMINA BEACH Date 23 Nov 2026 Card 420274xxxxxx3731 | BUNNINGS 338000
            Guardian Childca - Direct Debit - Receipt 105684 A00NXYYQ0EL6 | Guardian Childca
            Atomic PVC Fencing 2026195 - Osko Payment to 062259 10277639 - Receipt 368117  - Ref 2026195 | Atomic PVC Fencing 2026195
            B L MURPHY Slab - Osko Payment to +61-404050710 - Receipt 345498  - Ref slab | B L MURPHY Slab
            Pearler  - Osko Payment to lauren263881@pay.pearler.com - Receipt 789816 | Pearler
            Internal Transfer - Internal Transfer - Receipt 294049 Orange One Low Rate Classic 0090155968 | Internal Transfer
            2026195 - Transfer to Atomic PVC Fencing - Receipt 776395 To 062259 10277639 | Transfer to Atomic PVC Fencing
            Transfer to Lauren Bishop - Receipt 285327 To 182182 15872856 - Transfer to Lauren Bishop - Receipt 285327 To 182182 15872856 | Transfer to Lauren Bishop
            water - BPAY Bill Payment - Receipt 263966 To CENTRAL COAST COUNC 04964037 | water - CENTRAL COAST COUNC
            CCS PAYMENT      000023738462 CCS  - Receipt 157015 | CCS PAYMENT      000023738462 CCS
            CRYPTO TAX - KOIN... - Visa Purchase - Receipt 188386Foreign Currency Amount:  0In GREATER LOND Date 15 Sep 2026 Card 420274xxxxxx3731 | CRYPTO TAX - KOIN...
            NP-Ettalong Beach NewsaEt talong Beac0 - Receipt 2193ATM owner fee of $2.90 charged by NP-Ettalong Beach NewsaEt talong Beac0Date 10 Sep 2026 Time 11:39AM Card 462263xxxxxx2829 | NP-Ettalong Beach NewsaEt talong Beac0
            """)
    void stripsBankMetadata(String raw, String expected) {
        assertThat(BankDescriptorParser.cleanMerchant(raw)).isEqualTo(expected);
        assertThat(BankDescriptorParser.isVerbose(raw)).isTrue();
    }

    @Test
    void handlesQuotesAndDoubleEncodedAmpersands() {
        assertThat(BankDescriptorParser.cleanMerchant(
                "\"Salary - Salary Deposit - Receipt 127954ROKT PTY LTD     PAYROLL 31102026 \""))
                .isEqualTo("Salary");
        assertThat(BankDescriptorParser.cleanMerchant(
                "\"Helene Ouisse Lauren and Tim - Dani p... - Osko Payment to +61-423511476 - Receipt 822386 Lauren and Tim - Dani present \""))
                .isEqualTo("Helene Ouisse Lauren and Tim - Dani p...");
        assertThat(BankDescriptorParser.cleanMerchant(
                "COULSON REMOVALS &amp;amp; STORAGE 65... - Osko Payment to 033157 933862 - Receipt 828621 655220  - Ref 655220"))
                .isEqualTo("COULSON REMOVALS & STORAGE 65...");
        assertThat(BankDescriptorParser.cleanMerchant(
                "\"MS Danielle St Jean Severino Gin - Deposit - Receipt 155154 \""))
                .isEqualTo("MS Danielle St Jean Severino Gin");
    }

    @ParameterizedTest(name = "unchanged: {0}")
    @CsvSource(delimiter = '|', textBlock = """
            BACKBLAZE INC
            TST* IX CAFE - BROOKLYN
            ALDI STORES - UMINA       UMINA BEACH
            Payment Thank You - Web
            SQ *MANHATTAN - FIDI - JO
            TST*THE SMITH - LINCOLN   New York  60.39  USD 3.36 AUD
            Linkt Sixt - Rental /
            APPLE.COM/BILL
            Kindle Unltd*4F8H781T3
            """)
    void leavesOtherFormatsAlone(String raw) {
        assertThat(BankDescriptorParser.cleanMerchant(raw)).isEqualTo(raw.trim());
        assertThat(BankDescriptorParser.isVerbose(raw)).isFalse();
    }

    @Test
    void receiptMarkerWithoutChannelIsLeftAlone() {
        String odd = "Receipt Printer Supplies - Officeworks";
        assertThat(BankDescriptorParser.cleanMerchant(odd)).isEqualTo(odd);
    }

    @Test
    void nullAndBlank() {
        assertThat(BankDescriptorParser.cleanMerchant(null)).isNull();
        assertThat(BankDescriptorParser.cleanMerchant("   ")).isEqualTo("");
        assertThat(BankDescriptorParser.isVerbose(null)).isFalse();
    }

    @Test
    void parsesForeignAmount() {
        assertThat(BankDescriptorParser.foreignAmount(
                "BACKBLAZE INC - Visa Purchase - Receipt 105004Foreign Currency Amount: USD 6.2In BACKBLAZE.CO Date 26 Nov 2026 Card 420274xxxxxx3731"))
                .hasValueSatisfying(fx -> {
                    assertThat(fx.currency()).isEqualTo("USD");
                    assertThat(fx.amount()).isEqualByComparingTo(new BigDecimal("6.2"));
                });
        assertThat(BankDescriptorParser.foreignAmount(
                "CRYPTO TAX - KOIN... - Visa Purchase - Receipt 188386Foreign Currency Amount:  0In GREATER LOND")).isEmpty();
        assertThat(BankDescriptorParser.foreignAmount("BACKBLAZE INC")).isEmpty();
    }
}
