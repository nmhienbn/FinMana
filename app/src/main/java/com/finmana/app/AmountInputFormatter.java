package com.finmana.app;

import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;


/** Formats an amount with thousands separators while the user types. */
public final class AmountInputFormatter implements TextWatcher {
    private final EditText editText;
    private boolean formatting;

    private AmountInputFormatter(EditText editText) {
        this.editText = editText;
    }

    public static void attach(EditText editText) {
        // Attaching twice (e.g. when a list row is re-bound) makes two formatters fight over
        // the same text and crash on setSelection; keep exactly one per field.
        if (editText.getTag(R.id.tag_amount_formatter) != null) return;
        AmountInputFormatter formatter = new AmountInputFormatter(editText);
        editText.setTag(R.id.tag_amount_formatter, formatter);
        editText.addTextChangedListener(formatter);
    }

    public static long parse(String value) {
        try {
            String digits = value == null ? "" : value.replaceAll("[^0-9]", "");
            return digits.isEmpty() ? 0 : Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }

    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

    @Override
    public void afterTextChanged(Editable editable) {
        if (formatting) return;
        String digits = editable.toString().replaceAll("[^0-9]", "");
        if (digits.length() > 18) digits = digits.substring(0, 18);
        digits = digits.replaceFirst("^0+(?=\\d)", "");
        String formatted = digits.isEmpty() ? "" : MoneyFormat.group(Long.parseLong(digits));
        if (formatted.equals(editable.toString())) return;
        formatting = true;
        try {
            editable.replace(0, editable.length(), formatted);
            // Other watchers may have changed the text during replace(): clamp to what is there now.
            android.text.Selection.setSelection(editable, editable.length());
        } finally {
            formatting = false;
        }
    }
}
