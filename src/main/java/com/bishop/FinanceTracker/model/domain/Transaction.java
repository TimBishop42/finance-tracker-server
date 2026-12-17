package com.bishop.FinanceTracker.model.domain;

import com.bishop.FinanceTracker.util.BankDescriptorParser;
import com.bishop.FinanceTracker.util.BooleanToIntegerConverter;
import com.bishop.FinanceTracker.model.json.TransactionJson;
import com.bishop.FinanceTracker.util.DateUtil;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Data
@Entity(name = "transactions")
@Table(name = "transactions")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long transactionId;

    @Column(nullable = false)
    private String category;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private Long transactionDateTime;

    @Column(nullable = false)
    private String transactionDate;

    private String businessName;

    /**
     * The bank's original description when {@link #businessName} was cleaned from it
     * (see {@link com.bishop.FinanceTracker.util.BankDescriptorParser}); null when the
     * description was already clean. Kept so nothing the bank sent is ever lost.
     */
    @Column(name = "raw_description", columnDefinition = "TEXT")
    private String rawDescription;

    private String comment;

    @Column(nullable = false)
    @Convert(converter = BooleanToIntegerConverter.class)
    private boolean essential;

    private Long createTime;

    @Column(name = "transaction_type")
    private String transactionType = "EXPENSE";

    public static Transaction from(TransactionJson transactionJson) {
        String original = transactionJson.getBusinessName();
        String cleaned = BankDescriptorParser.cleanMerchant(original);
        boolean changed = original != null && !original.equals(cleaned);
        return Transaction.builder()
                .category(transactionJson.getCategory())
                .amount(BigDecimal.valueOf(Double.parseDouble(transactionJson.getAmount())))
                .transactionDateTime(transactionJson.getTransactionDate())
                .transactionDate(DateUtil.getLocalizedDateString(transactionJson.getTransactionDate(), DateUtil.APP_ZONE))
                .comment(transactionJson.getComment())
                .businessName(cleaned)
                .rawDescription(changed ? original : null)
                .essential(transactionJson.isEssential())
                .createTime(System.currentTimeMillis())
                .transactionType(transactionJson.getTransactionType() != null ? transactionJson.getTransactionType() : "EXPENSE")
                .build();
    }
}
