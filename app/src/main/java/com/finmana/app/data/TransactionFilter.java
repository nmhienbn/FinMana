package com.finmana.app.data;

import androidx.annotation.Nullable;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure filtering and ordering rules for the top-level transactions list. */
public final class TransactionFilter {
    private TransactionFilter() {}

    public enum SortOrder {
        NEWEST,
        OLDEST,
        AMOUNT_DESC,
        AMOUNT_ASC
    }

    /** The user-facing kind choices, including the direction of a repayment. */
    public enum Kind {
        EXPENSE,
        BILL_OR_ADVANCE,
        RECEIVABLE_LOAN,
        REPAYMENT,
        REPAYMENT_RECEIVED,
        REFUND,
        INTERNAL_TRANSFER,
        INCOME
    }

    /** Immutable criteria; empty sets mean that dimension is unrestricted. */
    public static final class Criteria implements Serializable {
        private static final long serialVersionUID = 1L;
        public static final Criteria DEFAULT = new Builder().build();

        @Nullable public final TransactionType type;
        public final Set<String> categories;
        public final Set<String> sources;
        public final Set<Kind> kinds;
        @Nullable public final Long minimumAmount;
        @Nullable public final Long maximumAmount;
        @Nullable public final String debtPerson;
        public final SortOrder sortOrder;

        private Criteria(Builder builder) {
            type = builder.type;
            categories = immutableCopy(builder.categories);
            sources = immutableCopy(builder.sources);
            kinds = Collections.unmodifiableSet(new LinkedHashSet<>(builder.kinds));
            minimumAmount = builder.minimumAmount;
            maximumAmount = builder.maximumAmount;
            debtPerson = clean(builder.debtPerson);
            sortOrder = builder.sortOrder;
        }

        public boolean hasActiveFilters() {
            return type != null || !categories.isEmpty() || !sources.isEmpty() || !kinds.isEmpty()
                || minimumAmount != null || maximumAmount != null || debtPerson != null;
        }

        /** Filters without changing the treatment of split parents or their parts. */
        public List<MoneyTransaction> apply(@Nullable List<MoneyTransaction> transactions) {
            List<MoneyTransaction> result = new ArrayList<>();
            if (transactions == null || transactions.isEmpty()) return result;
            Map<String, List<MoneyTransaction>> parts = SplitSupport.partsByParent(transactions);
            Map<String, MoneyTransaction> bySyncId = new java.util.HashMap<>();
            for (MoneyTransaction transaction : transactions) {
                if (transaction != null && transaction.syncId != null) {
                    bySyncId.put(transaction.syncId, transaction);
                }
            }
            for (MoneyTransaction transaction : SplitSupport.topLevel(transactions)) {
                if (matches(transaction, parts.get(transaction.syncId), bySyncId)) {
                    result.add(transaction);
                }
            }
            result.sort(comparator());
            return result;
        }

        public boolean matches(MoneyTransaction transaction,
                               @Nullable List<MoneyTransaction> parts) {
            return matches(transaction, parts, null);
        }

        private boolean matches(MoneyTransaction transaction,
                                @Nullable List<MoneyTransaction> parts,
                                @Nullable Map<String, MoneyTransaction> bySyncId) {
            if (transaction == null || transaction.deleted || transaction.isSplitPart()) return false;
            if (type != null && transaction.type != type) return false;
            if (!categories.isEmpty() && !matchesAnyCategory(transaction, parts)) return false;
            if (!sources.isEmpty() && !containsIgnoreCase(sources, transaction.sourceName)) return false;
            if (!kinds.isEmpty() && !matchesAnyKind(transaction)) return false;
            if (minimumAmount != null && transaction.amount < minimumAmount) return false;
            if (maximumAmount != null && transaction.amount > maximumAmount) return false;
            return debtPerson == null || matchesPerson(transaction, parts, debtPerson)
                || repaysPerson(transaction, bySyncId, debtPerson);
        }

        /** A repayment carries no name itself; it belongs to the person of the row it repays. */
        private static boolean repaysPerson(MoneyTransaction transaction,
                                            @Nullable Map<String, MoneyTransaction> bySyncId,
                                            String person) {
            if (bySyncId == null || !transaction.isRepayment()
                    || transaction.reimbursementForSyncId == null) return false;
            MoneyTransaction target = bySyncId.get(transaction.reimbursementForSyncId);
            return target != null && DebtNames.matchesCounterparty(target.debtParty, person);
        }

        public Comparator<MoneyTransaction> comparator() {
            Comparator<MoneyTransaction> byNewest = (first, second) ->
                Long.compare(second.occurredAt, first.occurredAt);
            Comparator<MoneyTransaction> byOldest = (first, second) ->
                Long.compare(first.occurredAt, second.occurredAt);
            switch (sortOrder) {
                case OLDEST:
                    return byOldest;
                case AMOUNT_DESC:
                    return Comparator.comparingLong((MoneyTransaction tx) -> tx.amount)
                        .reversed().thenComparing(byNewest);
                case AMOUNT_ASC:
                    return Comparator.comparingLong((MoneyTransaction tx) -> tx.amount)
                        .thenComparing(byNewest);
                case NEWEST:
                default:
                    return byNewest;
            }
        }

        public Builder toBuilder() {
            return new Builder()
                .withType(type)
                .withCategories(categories)
                .withSources(sources)
                .withKinds(kinds)
                .withAmountRange(minimumAmount, maximumAmount)
                .withDebtPerson(debtPerson)
                .withSortOrder(sortOrder);
        }

        /** Clears only predicates, retaining the selected ordering. */
        public Criteria clearFilters() {
            return toBuilder().withType(null).withCategories(Collections.emptyList())
                .withSources(Collections.emptyList()).withKinds(Collections.emptyList())
                .withAmountRange(null, null).withDebtPerson(null).build();
        }

        /**
         * Whether a split part of a matching parent should count toward filtered totals: with a
         * category or person filter only the matching parts count, so totals agree with reports.
         */
        public boolean countsPart(@Nullable MoneyTransaction part) {
            if (part == null || part.deleted) return false;
            if (!categories.isEmpty() && !matchesAnyCategory(part, null)) return false;
            return debtPerson == null || DebtNames.matchesCounterparty(part.debtParty, debtPerson);
        }

        private boolean matchesAnyCategory(MoneyTransaction transaction,
                                           @Nullable List<MoneyTransaction> parts) {
            for (String category : categories) {
                if (SplitSupport.matchesCategory(transaction, parts, category)) return true;
            }
            return false;
        }

        private boolean matchesAnyKind(MoneyTransaction transaction) {
            TransactionKind mapped = TransactionKindMapper.fromTransaction(transaction);
            for (Kind kind : kinds) {
                switch (kind) {
                    case EXPENSE:
                        if (mapped == TransactionKind.ORDINARY
                                && transaction.type == TransactionType.EXPENSE) return true;
                        break;
                    case BILL_OR_ADVANCE:
                        if (mapped == TransactionKind.BILL_OR_ADVANCE) return true;
                        break;
                    case RECEIVABLE_LOAN:
                        if (mapped == TransactionKind.RECEIVABLE_LOAN) return true;
                        break;
                    case REPAYMENT:
                        if (mapped == TransactionKind.REPAYMENT
                                && transaction.type == TransactionType.EXPENSE) return true;
                        break;
                    case REPAYMENT_RECEIVED:
                        if (mapped == TransactionKind.REPAYMENT
                                && transaction.type == TransactionType.INCOME) return true;
                        break;
                    case REFUND:
                        if (mapped == TransactionKind.REFUND) return true;
                        break;
                    case INTERNAL_TRANSFER:
                        if (mapped == TransactionKind.INTERNAL_TRANSFER) return true;
                        break;
                    case INCOME:
                        if (mapped == TransactionKind.ORDINARY
                                && transaction.type == TransactionType.INCOME) return true;
                        break;
                }
            }
            return false;
        }

        private static boolean matchesPerson(MoneyTransaction transaction,
                                             @Nullable List<MoneyTransaction> parts,
                                             String person) {
            if (DebtNames.matchesCounterparty(transaction.debtParty, person)) return true;
            if (parts == null) return false;
            for (MoneyTransaction part : parts) {
                if (part != null && !part.deleted
                        && DebtNames.matchesCounterparty(part.debtParty, person)) return true;
            }
            return false;
        }

        private static <T> Set<T> immutableCopy(Collection<T> values) {
            return Collections.unmodifiableSet(new LinkedHashSet<>(values));
        }
    }

    public static final class Builder {
        @Nullable private TransactionType type;
        private final Set<String> categories = new LinkedHashSet<>();
        private final Set<String> sources = new LinkedHashSet<>();
        private final Set<Kind> kinds = new LinkedHashSet<>();
        @Nullable private Long minimumAmount;
        @Nullable private Long maximumAmount;
        @Nullable private String debtPerson;
        private SortOrder sortOrder = SortOrder.NEWEST;

        public Builder withType(@Nullable TransactionType value) {
            type = value;
            return this;
        }

        public Builder withCategories(@Nullable Collection<String> values) {
            categories.clear();
            addCleanValues(categories, values, false);
            return this;
        }

        public Builder withSources(@Nullable Collection<String> values) {
            sources.clear();
            addCleanValues(sources, values, false);
            return this;
        }

        public Builder withKinds(@Nullable Collection<Kind> values) {
            kinds.clear();
            if (values != null) {
                for (Kind value : values) if (value != null) kinds.add(value);
            }
            return this;
        }

        public Builder withAmountRange(@Nullable Long minimum, @Nullable Long maximum) {
            minimumAmount = minimum;
            maximumAmount = maximum;
            return this;
        }

        public Builder withDebtPerson(@Nullable String value) {
            debtPerson = clean(value);
            return this;
        }

        public Builder withSortOrder(@Nullable SortOrder value) {
            sortOrder = value == null ? SortOrder.NEWEST : value;
            return this;
        }

        public Criteria build() {
            return new Criteria(this);
        }
    }

    private static boolean containsIgnoreCase(Set<String> values, @Nullable String sought) {
        String cleanSought = clean(sought);
        if (cleanSought == null) return false;
        for (String value : values) {
            if (value.equalsIgnoreCase(cleanSought)) return true;
        }
        return false;
    }

    private static void addCleanValues(Set<String> destination,
                                       @Nullable Collection<String> values,
                                       boolean ignoreCase) {
        if (values == null) return;
        for (String value : values) {
            String cleaned = clean(value);
            if (cleaned != null) destination.add(cleaned);
        }
    }

    @Nullable
    private static String clean(@Nullable String value) {
        if (value == null) return null;
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }
}
