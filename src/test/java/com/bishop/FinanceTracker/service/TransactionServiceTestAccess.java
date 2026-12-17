package com.bishop.FinanceTracker.service;

import com.bishop.FinanceTracker.model.domain.Transaction;

/** Test-only bridge to package-private TransactionService helpers. */
public final class TransactionServiceTestAccess {
    private TransactionServiceTestAccess() {
    }

    public static boolean sameDescription(Transaction existing, Transaction incoming) {
        return TransactionService.sameDescription(existing, incoming);
    }
}
