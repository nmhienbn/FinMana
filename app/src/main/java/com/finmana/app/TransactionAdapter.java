package com.finmana.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.finmana.app.data.FinanceCalculator;
import com.finmana.app.data.MoneyTransaction;
import com.finmana.app.data.TransactionType;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

class TransactionAdapter extends RecyclerView.Adapter<TransactionAdapter.VH> {
    static final int TYPE_HEADER = 0;
    static final int TYPE_TRANSACTION = 1;
    static final int TYPE_PART = 2;
    private List<Row> rows = new ArrayList<>();
    private boolean showDateHeaders = true;
    private Map<String, List<MoneyTransaction>> partsByParent = new LinkedHashMap<>();
    private final List<MoneyTransaction> accountingTransactions = new ArrayList<>();
    private final Set<String> expandedParents = new LinkedHashSet<>();
    private final OnItemClickListener listener;
    private final OnItemClickListener partListener;
    private final Runnable refreshListener;

    private static class Row {
        LocalDate day;
        long dayNet;
        MoneyTransaction transaction;
        boolean part;
    }

    interface OnItemClickListener {
        void onItemClick(MoneyTransaction tx);
    }

    TransactionAdapter(OnItemClickListener listener, OnItemClickListener partListener,
                       Runnable refreshListener) {
        this.listener = listener;
        this.partListener = partListener;
        this.refreshListener = refreshListener;
    }

    void setItems(List<MoneyTransaction> items, Map<String, List<MoneyTransaction>> parts,
                  boolean showDateHeaders) {
        setItems(items, parts, showDateHeaders, null);
    }

    /**
     * @param countedNet when given, day headers sum these per-row amounts, so a filtered list's
     *                   headers count only the split parts the filter selected.
     */
    void setItems(List<MoneyTransaction> items, Map<String, List<MoneyTransaction>> parts,
                  boolean showDateHeaders, @androidx.annotation.Nullable Map<String, Long> countedNet) {
        this.partsByParent = parts;
        this.showDateHeaders = showDateHeaders;
        accountingTransactions.clear();
        accountingTransactions.addAll(items);
        for (List<MoneyTransaction> children : parts.values()) {
            accountingTransactions.addAll(children);
        }
        rows = new ArrayList<>();
        if (!showDateHeaders) {
            for (MoneyTransaction transaction : items) {
                Row row = new Row();
                row.transaction = transaction;
                rows.add(row);
                List<MoneyTransaction> children = partsByParent.get(transaction.syncId);
                if (children != null && expandedParents.contains(transaction.syncId)) {
                    for (MoneyTransaction part : children) {
                        Row child = new Row();
                        child.transaction = part;
                        child.part = true;
                        rows.add(child);
                    }
                }
            }
            notifyDataSetChanged();
            return;
        }
        Map<LocalDate, List<MoneyTransaction>> grouped = new LinkedHashMap<>();
        for (MoneyTransaction transaction : items) {
            LocalDate day = Instant.ofEpochMilli(transaction.occurredAt)
                .atZone(ZoneId.systemDefault()).toLocalDate();
            grouped.computeIfAbsent(day, ignored -> new ArrayList<>()).add(transaction);
        }
        for (Map.Entry<LocalDate, List<MoneyTransaction>> entry : grouped.entrySet()) {
            long net = 0;
            for (MoneyTransaction transaction : entry.getValue()) {
                Long counted = countedNet == null ? null : countedNet.get(transaction.syncId);
                if (counted != null) {
                    net += counted;
                    continue;
                }
                if (transaction.type == TransactionType.INCOME) {
                    net += FinanceCalculator.incomeForReport(transaction, accountingTransactions);
                } else {
                    net -= FinanceCalculator.expenseForReport(transaction);
                }
                List<MoneyTransaction> children = partsByParent.get(transaction.syncId);
                if (children != null) {
                    for (MoneyTransaction part : children) {
                        if (part.type == TransactionType.INCOME) {
                            net += FinanceCalculator.incomeForReport(part, accountingTransactions);
                        } else {
                            net -= FinanceCalculator.expenseForReport(part);
                        }
                    }
                }
            }
            Row header = new Row();
            header.day = entry.getKey();
            header.dayNet = net;
            rows.add(header);
            for (MoneyTransaction transaction : entry.getValue()) {
                Row row = new Row();
                row.transaction = transaction;
                rows.add(row);
                List<MoneyTransaction> children = partsByParent.get(transaction.syncId);
                if (children != null && expandedParents.contains(transaction.syncId)) {
                    for (MoneyTransaction part : children) {
                        Row child = new Row();
                        child.transaction = part;
                        child.part = true;
                        rows.add(child);
                    }
                }
            }
        }
        notifyDataSetChanged();
    }

    boolean isGroupStart(int position) {
        if (position < 0 || position >= rows.size()) return false;
        if (!showDateHeaders) return !rows.get(position).part;
        return position == 0 || getItemViewType(position - 1) == TYPE_HEADER;
    }

    boolean isGroupEnd(int position) {
        if (position < 0 || position >= rows.size()) return false;
        if (!showDateHeaders) {
            return position == rows.size() - 1 || !rows.get(position + 1).part;
        }
        return position == rows.size() - 1 || getItemViewType(position + 1) == TYPE_HEADER;
    }

    boolean hasDivider(int position) {
        if (position < 0 || position >= rows.size() - 1) return false;
        if (!showDateHeaders) return rows.get(position + 1).part;
        return getItemViewType(position) != TYPE_HEADER
            && getItemViewType(position + 1) != TYPE_HEADER;
    }

    MoneyTransaction getTransactionAt(int position) {
        if (position < 0 || position >= rows.size()) return null;
        Row row = rows.get(position);
        return row.part ? null : row.transaction;
    }

    @Override
    public int getItemViewType(int position) {
        if (position < 0 || position >= rows.size()) return TYPE_HEADER;
        Row row = rows.get(position);
        return row.day != null ? TYPE_HEADER : row.part ? TYPE_PART : TYPE_TRANSACTION;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
            .inflate(viewType == TYPE_HEADER ? R.layout.item_day_header
                : viewType == TYPE_PART ? R.layout.item_transaction_part
                : R.layout.item_transaction, parent, false);
        return new VH(view);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Row row = rows.get(position);
        if (row.day != null) {
            LocalDate today = LocalDate.now();
            String date = row.day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            String label = date;
            if (row.day.equals(today)) {
                label = holder.itemView.getContext().getString(R.string.date_today, date);
            } else if (row.day.equals(today.minusDays(1))) {
                label = holder.itemView.getContext().getString(R.string.date_yesterday, date);
            }
            holder.textDayHeader.setText(label);
            holder.textDayNet.setText(holder.itemView.getContext().getString(
                R.string.amount_with_sign, row.dayNet >= 0 ? "+" : "−",
                MoneyFormat.format(Math.abs(row.dayNet))));
            holder.textDayNet.setTextColor(row.dayNet > 0
                ? ContextCompat.getColor(holder.itemView.getContext(), R.color.income)
                : row.dayNet < 0
                ? ContextCompat.getColor(holder.itemView.getContext(), R.color.expense)
                : MaterialColors.getColor(holder.textDayNet,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            holder.itemView.setOnClickListener(null);
            return;
        }
        MoneyTransaction tx = row.transaction;
        applyGroupShape(holder.itemView, isGroupStart(position), isGroupEnd(position),
            showDateHeaders);
        if (row.part) {
            TextView category = holder.itemView.findViewById(R.id.textPartCategory);
            TextView note = holder.itemView.findViewById(R.id.textPartNote);
            TextView amount = holder.itemView.findViewById(R.id.textPartAmount);
            category.setText(DisplayLabels.category(holder.itemView.getContext(), tx.category));
            note.setText(tx.note.trim().isEmpty() ? holder.itemView.getContext().getString(
                R.string.note_missing) : tx.note.trim());
            boolean income = tx.type == TransactionType.INCOME;
            amount.setText(MoneyFormat.signed(tx.amount, income));
            amount.setTextColor(ContextCompat.getColor(holder.itemView.getContext(),
                income ? R.color.income : R.color.expense));
            holder.itemView.setOnClickListener(v -> partListener.onItemClick(tx));
            return;
        }
        List<MoneyTransaction> children = partsByParent.get(tx.syncId);
        TransactionRowBinder.bind(holder.itemView, tx, false, children);
        holder.itemView.setOnClickListener(v -> listener.onItemClick(tx));
        View badge = holder.itemView.findViewById(R.id.textPurpose);
        if (tx.isSplitParent()) {
            badge.setClickable(true);
            badge.setFocusable(true);
            badge.setOnClickListener(v -> {
                if (!expandedParents.add(tx.syncId)) expandedParents.remove(tx.syncId);
                // Rebuild the flattened rows while keeping the active filters unchanged.
                refreshListener.run();
            });
        } else {
            badge.setClickable(false);
            badge.setFocusable(false);
            badge.setOnClickListener(null);
        }
    }

    private static void applyGroupShape(View view, boolean start, boolean end,
                                        boolean showDateHeaders) {
        if (!(view instanceof MaterialCardView)) return;
        MaterialCardView card = (MaterialCardView) view;
        if (card.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams params =
                (ViewGroup.MarginLayoutParams) card.getLayoutParams();
            int bottomMargin = !showDateHeaders && end
                ? Math.round(8 * card.getResources().getDisplayMetrics().density) : 0;
            if (params.bottomMargin != bottomMargin) {
                params.bottomMargin = bottomMargin;
                card.setLayoutParams(params);
            }
        }
        float radius = card.getResources().getDimension(R.dimen.card_corner_radius);
        card.setShapeAppearanceModel(card.getShapeAppearanceModel().toBuilder()
            .setTopLeftCornerSize(start ? radius : 0f)
            .setTopRightCornerSize(start ? radius : 0f)
            .setBottomLeftCornerSize(end ? radius : 0f)
            .setBottomRightCornerSize(end ? radius : 0f)
            .build());
        card.setStrokeWidth(0);
    }

    @Override public int getItemCount() { return rows.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView textDayHeader;
        TextView textDayNet;

        VH(View view) {
            super(view);
            textDayHeader = view.findViewById(R.id.textDayHeader);
            textDayNet = view.findViewById(R.id.textDayNet);
        }
    }
}
