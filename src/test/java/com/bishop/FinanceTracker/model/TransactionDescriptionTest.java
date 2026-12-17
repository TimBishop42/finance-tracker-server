package com.bishop.FinanceTracker.model;

import com.bishop.FinanceTracker.model.domain.Transaction;
import com.bishop.FinanceTracker.model.json.TransactionJson;
import com.bishop.FinanceTracker.service.TransactionServiceTestAccess;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Import-time description cleaning (Transaction.from) and the duplicate comparison it feeds. */
class TransactionDescriptionTest {

    private static final String RAW =
            "BACKBLAZE INC - Visa Purchase - Receipt 105004Foreign Currency Amount: USD 6.2In BACKBLAZE.CO Date 26 Nov 2026 Card 420274xxxxxx3731";

    private static Transaction from(String business) {
        return Transaction.from(TransactionJson.builder()
                .category("Bills").amount("9.46").transactionDate(1_796_000_000_000L)
                .businessName(business).transactionType("EXPENSE").build());
    }

    @Test
    void cleansVerboseDescriptionAndKeepsOriginal() {
        Transaction t = from(RAW);
        assertThat(t.getBusinessName()).isEqualTo("BACKBLAZE INC");
        assertThat(t.getRawDescription()).isEqualTo(RAW);
    }

    @Test
    void leavesCleanDescriptionAloneWithNoRawCopy() {
        Transaction t = from("APPLE.COM/BILL");
        assertThat(t.getBusinessName()).isEqualTo("APPLE.COM/BILL");
        assertThat(t.getRawDescription()).isNull();
    }

    @Test
    void reimportOfSameBankLineIsADuplicateButAnotherReceiptIsNot() {
        Transaction stored = from(RAW);
        assertThat(TransactionServiceTestAccess.sameDescription(stored, from(RAW))).isTrue();
        // Same merchant/amount/day but a different receipt = a genuine second purchase.
        assertThat(TransactionServiceTestAccess.sameDescription(stored, from(RAW.replace("105004", "105005")))).isFalse();
        // Legacy row stored before cleaning existed (no raw copy) still matches by merchant.
        Transaction legacy = Transaction.builder().businessName("BACKBLAZE INC").build();
        assertThat(TransactionServiceTestAccess.sameDescription(legacy, from(RAW))).isTrue();
    }
}
