package com.bishop.FinanceTracker.controller;

import com.bishop.FinanceTracker.model.domain.Subscription;
import com.bishop.FinanceTracker.model.domain.Transaction;
import com.bishop.FinanceTracker.model.json.SubscriptionDashboardResponse;
import com.bishop.FinanceTracker.model.json.SubscriptionRequest;
import com.bishop.FinanceTracker.model.recurring.RecurringCandidate;
import com.bishop.FinanceTracker.repository.SubscriptionRepository;
import com.bishop.FinanceTracker.service.SubscriptionService;
import com.bishop.FinanceTracker.util.DateUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Controller + service + JPA (H2) coverage for subscription lifecycle fixes:
 * deleting works (it used to 500 — no transaction), stale commitments auto-lapse,
 * "still active" sticks, and "charged as" patterns match app-store style charges.
 */
@SpringBootTest
@ActiveProfiles("test")
class SubscriptionLifecycleIntegrationTest {

    private static final ZoneId ZONE = DateUtil.APP_ZONE;

    @Autowired
    private SubscriptionController controller;
    @Autowired
    private SubscriptionService service;
    @Autowired
    private SubscriptionRepository repository;

    private static SubscriptionRequest req(String name, String amount, String cycle) {
        SubscriptionRequest r = new SubscriptionRequest();
        r.setName(name);
        r.setAmount(amount);
        r.setKind("subscription");
        r.setBillingCycle(cycle);
        return r;
    }

    private Subscription saveAged(String name, String cycle, int createdDaysAgo, String paidDates) {
        long created = LocalDate.now(ZONE).minusDays(createdDaysAgo).atStartOfDay(ZONE).toInstant().toEpochMilli();
        return repository.save(Subscription.builder()
                .source("manual").kind("subscription").status("active")
                .name(name).billingCycle(cycle).amount(new BigDecimal("12.99"))
                .paidDates(paidDates).createTime(created).build());
    }

    private static Transaction charge(String businessName, String raw, double amount, LocalDate date) {
        return Transaction.builder()
                .transactionId(System.nanoTime())
                .businessName(businessName)
                .rawDescription(raw)
                .amount(BigDecimal.valueOf(amount))
                .transactionDateTime(date.atStartOfDay(ZONE).toInstant().toEpochMilli())
                .transactionDate(date.toString())
                .category("Entertainment")
                .transactionType("EXPENSE")
                .build();
    }

    @Test
    void deleteActuallyDeletes() {
        RecurringCandidate created = service.create(req("DeleteMe Streaming", "9.99", "monthly"));
        Long id = created.getSubscriptionId();
        assertEquals(HttpStatus.OK, controller.delete(id).getStatusCode());
        assertFalse(repository.existsById(id));
        assertEquals(HttpStatus.NOT_FOUND, controller.delete(id).getStatusCode());
    }

    @Test
    void neverPaidMonthlyLapsesAndLeavesTotals() {
        Subscription stale = saveAged("Kids Barbie Test", "monthly", 120, "");
        Subscription fresh = saveAged("Fresh Paid Test", "monthly", 120,
                LocalDate.now(ZONE).minusDays(10).toString());

        service.refreshLifecycle();

        assertEquals("lapsed", repository.findById(stale.getId()).orElseThrow().getStatus());
        assertEquals("active", repository.findById(fresh.getId()).orElseThrow().getStatus());

        SubscriptionDashboardResponse dash = service.dashboard();
        assertTrue(dash.getLapsed().stream().anyMatch(c -> stale.getId().equals(c.getSubscriptionId())));
        assertTrue(dash.getUpcoming().stream().noneMatch(c -> stale.getId().equals(c.getSubscriptionId())));
    }

    @Test
    void lastPaidLongAgoLapsesButAnnualWithinWindowDoesNot() {
        Subscription oldMonthly = saveAged("Verizon Test", "monthly", 400, LocalDate.now(ZONE).minusDays(160).toString());
        Subscription annual = saveAged("Annual VPN Test", "annual", 400, LocalDate.now(ZONE).minusDays(170).toString());

        service.refreshLifecycle();

        assertEquals("lapsed", repository.findById(oldMonthly.getId()).orElseThrow().getStatus());
        assertEquals("active", repository.findById(annual.getId()).orElseThrow().getStatus());
    }

    @Test
    void confirmingStillActiveSticks() {
        Subscription s = saveAged("Still Going Test", "monthly", 200, "");
        service.refreshLifecycle();
        assertEquals("lapsed", repository.findById(s.getId()).orElseThrow().getStatus());

        SubscriptionRequest keep = new SubscriptionRequest();
        keep.setStatus("active");
        service.update(s.getId(), keep);
        service.refreshLifecycle();

        Subscription after = repository.findById(s.getId()).orElseThrow();
        assertEquals("active", after.getStatus());
        assertEquals(LocalDate.now(ZONE).toString(), after.getLapseResetDate());
    }

    @Test
    void chargedAsPatternMatchesAppStoreChargeAndRevivesLapsed() {
        SubscriptionRequest r = req("Kids Magical Fashion Test", "12.99", "monthly");
        r.setMatchPattern("APPLE.COM/BILL");
        Long id = service.create(r).getSubscriptionId();
        Subscription s = repository.findById(id).orElseThrow();
        s.setStatus("lapsed");
        repository.save(s);

        // Different amount → no match (amount still has to agree).
        service.tryMatchAndMarkPaid(charge("APPLE.COM/BILL", null, 31.54, LocalDate.now(ZONE)));
        assertEquals("", repository.findById(id).orElseThrow().getPaidDates());

        service.tryMatchAndMarkPaid(charge("APPLE.COM/BILL", null, 12.99, LocalDate.now(ZONE)));
        Subscription after = repository.findById(id).orElseThrow();
        assertEquals(LocalDate.now(ZONE).toString(), after.getPaidDates());
        assertEquals("active", after.getStatus());
    }

    @Test
    void chargedAsPatternAlsoSearchesBanksOriginalText() {
        SubscriptionRequest r = req("Backups Test", "9.46", "monthly");
        r.setMatchPattern("backblaze.co");
        r.setAmountVariable(true);
        Long id = service.create(r).getSubscriptionId();

        service.tryMatchAndMarkPaid(charge("BACKBLAZE INC",
                "BACKBLAZE INC - Visa Purchase - Receipt 105004Foreign Currency Amount: USD 6.2In BACKBLAZE.CO Date 26 Nov 2026 Card 420274xxxxxx3731",
                9.46, LocalDate.now(ZONE)));

        assertEquals(LocalDate.now(ZONE).toString(), repository.findById(id).orElseThrow().getPaidDates());
    }

    @Test
    void statusOnlyUpdateKeepsOtherFields() {
        SubscriptionRequest r = req("Partial Update Test", "50.00", "monthly");
        r.setAmountVariable(true);
        r.setMatchPattern("SOMEBANK TEXT");
        Long id = service.create(r).getSubscriptionId();

        SubscriptionRequest cancel = new SubscriptionRequest();
        cancel.setStatus("cancelled");
        service.update(id, cancel);

        Subscription after = repository.findById(id).orElseThrow();
        assertEquals("cancelled", after.getStatus());
        assertTrue(after.getAmountVariable());
        assertEquals("SOMEBANK TEXT", after.getMatchPattern());
        assertEquals(0, new BigDecimal("50.00").compareTo(after.getAmount()));
    }

    @Test
    void backfillThatFindsRecentPaymentsReactivatesLapsed() {
        Subscription s = saveAged("Lapsed Then Found Test", "monthly", 200, "");
        s.setStatus("lapsed");
        s.setMatchPattern("GOOGLE *FOUND");
        repository.save(s);

        service.backfillFromHistory(s.getId(), java.util.List.of(
                charge("GOOGLE *FOUND TEST", null, 12.99, LocalDate.now(ZONE).minusDays(5))));

        assertEquals("active", repository.findById(s.getId()).orElseThrow().getStatus());
    }
}
