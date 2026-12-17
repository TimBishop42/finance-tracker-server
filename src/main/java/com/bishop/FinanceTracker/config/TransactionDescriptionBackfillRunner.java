package com.bishop.FinanceTracker.config;

import com.bishop.FinanceTracker.model.domain.Transaction;
import com.bishop.FinanceTracker.repository.TransactionRepository;
import com.bishop.FinanceTracker.service.TransactionService;
import com.bishop.FinanceTracker.util.BankDescriptorParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * One-time, idempotent cleanup of transactions imported before descriptions were
 * cleaned on import: moves the bank's verbose text into {@code raw_description} and
 * keeps just the merchant in {@code business_name} (see {@link BankDescriptorParser}).
 *
 * <p>Only rows with no {@code raw_description} yet are considered, and only those the
 * parser actually changes, so re-running is a no-op and nothing is ever lost.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TransactionDescriptionBackfillRunner implements ApplicationRunner {

    private final TransactionRepository transactionRepository;
    private final TransactionService transactionService;

    @Override
    public void run(ApplicationArguments args) {
        int changed = backfill();
        if (changed > 0) {
            transactionService.reloadCache();
        }
    }

    /** @return number of rows updated */
    int backfill() {
        List<Transaction> toSave = new ArrayList<>();
        for (Transaction t : transactionRepository.findAll()) {
            if (t.getRawDescription() != null || t.getBusinessName() == null) {
                continue;
            }
            String original = t.getBusinessName();
            String cleaned = BankDescriptorParser.cleanMerchant(original);
            if (cleaned == null || cleaned.isBlank() || cleaned.equals(original)) {
                continue;
            }
            t.setRawDescription(original);
            t.setBusinessName(cleaned);
            toSave.add(t);
        }
        if (!toSave.isEmpty()) {
            transactionRepository.saveAll(toSave);
            log.info("Cleaned {} transaction description(s); originals kept in raw_description", toSave.size());
        }
        return toSave.size();
    }
}
