package com.finmana.app.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Pure JVM planning and validation for person-based shared-bill splits. */
public final class ShareBillPlanner {
    public static final String DEFAULT_ME_NAME = "Tôi";

    public enum ValidationError {
        TOO_FEW_PARTICIPANTS,
        NON_POSITIVE_TOTAL,
        NON_POSITIVE_AMOUNT,
        UNDER_ALLOCATED,
        OVER_ALLOCATED,
        FRIEND_NAME_REQUIRED,
        MULTIPLE_ME,
        LINKED_REPAYMENT_REMOVAL
    }

    /** Mutable editor model. A null syncId denotes a participant without an existing split row. */
    public static final class Participant {
        public String syncId;
        public String name;
        public long amount;
        public boolean me;

        public Participant() {
            this(null, "", 0, false);
        }

        public Participant(String syncId, String name, long amount, boolean me) {
            this.syncId = syncId;
            this.name = name == null ? "" : name;
            this.amount = amount;
            this.me = me;
        }

        public Participant copy() {
            return new Participant(syncId, name, amount, me);
        }
    }

    private ShareBillPlanner() {}

    /** Builds friends with a removable "Tôi" participant first. */
    public static List<Participant> participantsFromNames(List<String> friendNames) {
        return participantsFromNames(friendNames, true);
    }

    /** Builds a new modifiable list, trimming and deduplicating names in first-seen order. */
    public static List<Participant> participantsFromNames(List<String> friendNames,
                                                           boolean includeMe) {
        List<Participant> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (includeMe) {
            result.add(new Participant(null, DEFAULT_ME_NAME, 0, true));
            seen.add(DebtNames.normalize(DEFAULT_ME_NAME));
        }
        if (friendNames != null) {
            for (String value : friendNames) {
                String name = DebtNames.displayName(value);
                String normalized = DebtNames.normalize(name);
                if (normalized.isEmpty() || !seen.add(normalized)) continue;
                result.add(new Participant(null, name, 0, false));
            }
        }
        return result;
    }

    /** Equal split with "Tôi" included by default. */
    public static List<Participant> equalSplit(long total, List<String> friendNames) {
        return equalSplit(total, friendNames, true);
    }

    /** Equal split where each of the first remainder people receives one extra dong. */
    public static List<Participant> equalSplit(long total, List<String> friendNames,
                                                boolean includeMe) {
        return assignEqualAmounts(total, participantsFromNames(friendNames, includeMe));
    }

    /** Copies existing participants and assigns equal amounts, preserving ids, names and me flags. */
    public static List<Participant> assignEqualAmounts(long total, List<Participant> participants) {
        int count = participants == null ? 0 : participants.size();
        if (total < 0) throw new IllegalArgumentException("Total must not be negative");
        if (count == 0) throw new IllegalArgumentException("At least one participant is required");
        List<Participant> result = new ArrayList<>(count);
        long base = total / count;
        long remainder = total % count;
        for (int i = 0; i < count; i++) {
            Participant original = participants.get(i);
            if (original == null) throw new IllegalArgumentException("Participant must not be null");
            Participant copy = original.copy();
            copy.amount = base + (i < remainder ? 1 : 0);
            result.add(copy);
        }
        return result;
    }

    /** Collects every custom-allocation error instead of failing on only the first one. */
    public static Set<ValidationError> validateCustom(long total, List<Participant> participants) {
        Set<ValidationError> errors = EnumSet.noneOf(ValidationError.class);
        int count = participants == null ? 0 : participants.size();
        if (count < 2) errors.add(ValidationError.TOO_FEW_PARTICIPANTS);
        if (total <= 0) errors.add(ValidationError.NON_POSITIVE_TOTAL);

        long allocated = 0;
        boolean meSeen = false;
        if (participants != null) {
            for (Participant participant : participants) {
                if (participant == null) {
                    errors.add(ValidationError.NON_POSITIVE_AMOUNT);
                    errors.add(ValidationError.FRIEND_NAME_REQUIRED);
                    continue;
                }
                if (participant.amount <= 0) errors.add(ValidationError.NON_POSITIVE_AMOUNT);
                if (participant.me) {
                    if (meSeen) errors.add(ValidationError.MULTIPLE_ME);
                    meSeen = true;
                } else if (DebtNames.displayName(participant.name).isEmpty()) {
                    errors.add(ValidationError.FRIEND_NAME_REQUIRED);
                }
                if (participant.amount > 0) {
                    try {
                        allocated = Math.addExact(allocated, participant.amount);
                    } catch (ArithmeticException overflow) {
                        allocated = Long.MAX_VALUE;
                    }
                }
            }
        }
        if (allocated < total) errors.add(ValidationError.UNDER_ALLOCATED);
        else if (allocated > total) errors.add(ValidationError.OVER_ALLOCATED);
        return errors;
    }

    /** Builds drafts after structural validation; the exact positive sum is the participant total. */
    public static List<SplitDraft> buildDrafts(List<Participant> participants,
                                                String category, String note) {
        long total = 0;
        if (participants != null) {
            for (Participant participant : participants) {
                if (participant != null && participant.amount > 0) {
                    try {
                        total = Math.addExact(total, participant.amount);
                    } catch (ArithmeticException overflow) {
                        total = Long.MAX_VALUE;
                        break;
                    }
                }
            }
        }
        return buildDrafts(total, participants, category, note);
    }

    /**
     * Converts a valid plan to split drafts. Friends' whole parts are advances; "Tôi" never is.
     * Existing participant syncIds are copied exactly.
     */
    public static List<SplitDraft> buildDrafts(long total, List<Participant> participants,
                                                String category, String note) {
        Set<ValidationError> errors = validateCustom(total, participants);
        if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid participants: " + errors);
        List<SplitDraft> result = new ArrayList<>(participants.size());
        for (Participant participant : participants) {
            SplitDraft draft = new SplitDraft();
            draft.syncId = participant.syncId;
            draft.amount = participant.amount;
            draft.category = category == null ? "" : category;
            draft.note = note == null ? "" : note;
            draft.reimbursementFor = "";
            draft.auto = false;
            if (participant.me) {
                draft.advance = false;
                draft.advancedAmount = 0;
                draft.debtParty = "";
            } else {
                draft.advance = true;
                draft.advancedAmount = participant.amount;
                draft.debtParty = DebtNames.displayName(participant.name);
            }
            result.add(draft);
        }
        return result;
    }

    /**
     * Returns existing part ids that cannot disappear because active transactions repay them.
     * Renaming or changing a retained participant is safe when its syncId remains present.
     */
    public static List<String> protectedRepaymentRemovals(List<MoneyTransaction> oldParts,
                                                           List<MoneyTransaction> allTransactions,
                                                           List<Participant> newParticipants) {
        if (oldParts == null || oldParts.isEmpty()) return Collections.emptyList();
        Set<String> retained = new HashSet<>();
        if (newParticipants != null) {
            for (Participant participant : newParticipants) {
                if (participant != null && participant.syncId != null
                        && !participant.syncId.isEmpty()) {
                    retained.add(participant.syncId);
                }
            }
        }
        Set<String> repaymentTargets = new HashSet<>();
        if (allTransactions != null) {
            for (MoneyTransaction transaction : allTransactions) {
                if (transaction != null && !transaction.deleted
                        && transaction.reimbursementForSyncId != null
                        && !transaction.reimbursementForSyncId.isEmpty()) {
                    repaymentTargets.add(transaction.reimbursementForSyncId);
                }
            }
        }
        List<String> result = new ArrayList<>();
        Set<String> added = new HashSet<>();
        for (MoneyTransaction oldPart : oldParts) {
            if (oldPart == null || oldPart.deleted || oldPart.syncId == null
                    || retained.contains(oldPart.syncId)
                    || !repaymentTargets.contains(oldPart.syncId)) {
                continue;
            }
            if (added.add(oldPart.syncId)) result.add(oldPart.syncId);
        }
        return result;
    }

    public static boolean canRemoveParticipants(List<MoneyTransaction> oldParts,
                                                 List<MoneyTransaction> allTransactions,
                                                 List<Participant> newParticipants) {
        return protectedRepaymentRemovals(oldParts, allTransactions, newParticipants).isEmpty();
    }

    /** Validates both custom amounts and protected participant removals in one call. */
    public static Set<ValidationError> validateParticipantUpdate(
            long total, List<MoneyTransaction> oldParts, List<MoneyTransaction> allTransactions,
            List<Participant> newParticipants) {
        Set<ValidationError> result = validateCustom(total, newParticipants);
        if (!canRemoveParticipants(oldParts, allTransactions, newParticipants)) {
            result.add(ValidationError.LINKED_REPAYMENT_REMOVAL);
        }
        return result;
    }
}
