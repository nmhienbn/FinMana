package com.finmana.app.data.importer;

import com.finmana.app.data.TransactionType;

import java.util.Set;

/** Identifies self-transfers using only owner-confirmed counterparty names. */
public final class InternalTransferDetector {
    private InternalTransferDetector() {
    }

    public static boolean isInternal(StatementEntry entry, Set<String> ownerNames) {
        if (entry == null || ownerNames == null || ownerNames.isEmpty()) return false;
        String counterparty = TextNorm.norm(entry.counterparty);
        if (counterparty.isEmpty()) return false;
        for (String ownerName : ownerNames) {
            String owner = TextNorm.norm(ownerName);
            if (!owner.isEmpty() && containsWholePhrase(counterparty, owner)) return true;
        }
        return false;
    }

    public static String accountFrom(StatementEntry entry, String bankKey) {
        boolean income = entry != null && entry.type == TransactionType.INCOME;
        return income ? counterpartyBank(entry) : statementBank(bankKey);
    }

    public static String accountTo(StatementEntry entry, String bankKey) {
        boolean income = entry != null && entry.type == TransactionType.INCOME;
        return income ? statementBank(bankKey) : counterpartyBank(entry);
    }

    private static String statementBank(String bankKey) {
        String label = StatementBanks.label(bankKey);
        return label == null ? "" : label;
    }

    private static String counterpartyBank(StatementEntry entry) {
        return entry == null ? "" : StatementBanks.labelFromText(entry.counterpartyBank);
    }

    private static boolean containsWholePhrase(String text, String phrase) {
        int start = 0;
        while (start <= text.length() - phrase.length()) {
            int index = text.indexOf(phrase, start);
            if (index < 0) return false;
            int end = index + phrase.length();
            boolean leftBoundary = index == 0 || !isWordCharacter(text.charAt(index - 1));
            boolean rightBoundary = end == text.length()
                || !isWordCharacter(text.charAt(end));
            if (leftBoundary && rightBoundary) return true;
            start = index + 1;
        }
        return false;
    }

    private static boolean isWordCharacter(char value) {
        return Character.isLetterOrDigit(value) || value == '_';
    }
}
