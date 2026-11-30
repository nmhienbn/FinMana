package com.finmana.app;

import android.content.Context;

import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Shared open-advance labels and syncId lookup for edit and split editors. */
final class DebtOptionsHelper {
    private DebtOptionsHelper() {}

    static Map<String, String> bind(Context context, MaterialAutoCompleteTextView view,
                                     List<MoneyTransaction> transactions, String selectedSyncId) {
        Map<String, String> options = new LinkedHashMap<>();
        String selectedLabel = "";
        for (MoneyTransaction source : transactions) {
            if (!source.isAdvance() || source.deleted) continue;
            long remaining = FinanceCalculator.remainingDebt(source, transactions);
            if (remaining == 0) continue;
            String party = source.debtParty.isEmpty()
                ? context.getString(R.string.debt_unknown_party) : source.debtParty;
            String date = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                .format(new Date(source.occurredAt));
            String label = context.getString(R.string.debt_option_label, party,
                MoneyFormat.format(remaining), date);
            options.put(label, source.syncId);
            if (source.syncId.equals(selectedSyncId)) selectedLabel = label;
        }
        view.setAdapter(new NonFilteringArrayAdapter<>(context,
            android.R.layout.simple_dropdown_item_1line, new ArrayList<>(options.keySet())));
        view.setText(selectedLabel, false);
        return options;
    }
}
